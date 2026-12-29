import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, isNull, sql } from 'drizzle-orm';
import type { DropQuestion, DropReport } from '@bookorbit/types';

import { DB } from '../../db/db.module';
import { bookDockFiles, bookDockUnitFiles, bookFiles, books, libraryFolders, type BookDockFileRow } from '../../db/schema';
import type { Db } from '../db/db';
import { dropLibrary, dropMoves, drops } from '../db/schema';
import { bareTitle, type Name } from '../works/names';
import type { InLibrary } from './matching';

export type Drop = typeof drops.$inferSelect;
export type NewDrop = typeof drops.$inferInsert;
export type Move = typeof dropMoves.$inferSelect;

export interface Target {
  id: number;
  name: string;
  readOnly: boolean;
  folderId: number;
  path: string;
}

/** "Neil Gaiman, Terry Pratchett" are two, and "Taylor, Dennis" is one. */
export function people(authors: string): string[] {
  const parts = authors.split(/\s*[,;&/]\s*/).filter(Boolean);
  return parts.some((part) => !/\S\s+\S/.test(part)) ? authors.split(/\s*[;&/]\s*/).filter(Boolean) : parts;
}

/** Titles that only look like it, best first. The author's own books come on top of these. */
const MOST_ALIKE = 200;
const MOST_BY_AUTHOR = 2_000;

@Injectable()
export class DropRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** The libraries that can have a text and a recording in one book. */
  async libraries(): Promise<Target[]> {
    const { rows } = await this.db.execute<Record<string, unknown> & Target>(sql`
      select distinct on (l.id) l.id, l.name, l.read_only as "readOnly", f.id as "folderId", f.path
      from public.libraries l join public.library_folders f on f.library_id = l.id
      where l.organization_mode = 'book_per_folder' order by l.id, f.id`);
    return rows;
  }

  /** Every folder of every library. */
  async folders(): Promise<string[]> {
    return (await this.db.select({ path: libraryFolders.path }).from(libraryFolders)).map((folder) => folder.path);
  }

  async chosen(): Promise<number | null> {
    const [row] = await this.db.select().from(dropLibrary);
    return row?.libraryId ?? null;
  }

  async choose(libraryId: number): Promise<void> {
    await this.db.insert(dropLibrary).values({ id: 1, libraryId }).onConflictDoUpdate({ target: dropLibrary.id, set: { libraryId } });
  }

  /** Books that may be this one: all by the author, and those with a title like it, whoever wrote them. */
  async candidates(libraryId: number, names: readonly Name[], isbns: readonly string[]): Promise<InLibrary[]> {
    const plain = (text: unknown) => sql`public.bookorbit_unaccent(${text})`;
    const like = (word: string) => `%${word.replace(/[\\%_]/g, '\\$&')}%`;
    const found = [
      ...[...new Set(names.map((name) => bareTitle(name.title)))].map(
        (title) => sql`(select m.book_id from public.book_metadata m join public.books b on b.id = m.book_id
          where b.library_id = ${libraryId} and ${plain(sql`m.title`)} %> ${plain(title)}
          order by similarity(${plain(sql`m.title`)}, ${plain(title)}) desc limit ${MOST_ALIKE})`,
      ),
      ...[...new Set(names.flatMap((name) => people(name.author)))]
        .map((person) => person.split(/[^\p{L}]+/u).filter((word) => word.length > 2))
        .filter((words) => words.length > 0)
        .map(
          (words) => sql`(select ba.book_id from public.book_authors ba join public.authors a on a.id = ba.author_id
          where ${sql.join(
            words.map((word) => sql`${plain(sql`a.name`)} ilike ${plain(like(word))}`),
            sql` and `,
          )} limit ${MOST_BY_AUTHOR})`,
        ),
      ...(isbns.length > 0 ? [sql`(select book_id from public.book_metadata where isbn13 in ${[...isbns]} or isbn10 in ${[...isbns]})`] : []),
    ];
    if (found.length === 0) return [];
    const { rows } = await this.db.execute<Record<string, unknown> & InLibrary>(sql`
      select b.id, coalesce(m.title, '') as title, m.language, m.series_name as series, nullif(m.series_index, '') as number,
        array_remove(array[m.isbn13, m.isbn10]::text[], null) as isbns,
        array(select a.name from public.book_authors ba join public.authors a on a.id = ba.author_id where ba.book_id = b.id order by ba.display_order) as authors,
        array(select distinct lower(f.format) from public.book_files f where f.book_id = b.id and f.role = 'content' and f.format is not null) as formats
      from public.books b join public.book_metadata m on m.book_id = b.id
      where b.library_id = ${libraryId} and b.status = 'present' and b.id in (${sql.join(found, sql` union `)})`);
    return rows.map((row) => ({ ...row, number: row.number === null ? null : Number(row.number) }));
  }

  /** All that was taken from the drop folder and isn't in the library. A file with a reason to hold it waits for a person. */
  taken(root: string): Promise<BookDockFileRow[]> {
    return this.db
      .select()
      .from(bookDockFiles)
      .where(and(sql`starts_with(${bookDockFiles.absolutePath}, ${`${root}/`})`, eq(bookDockFiles.autoFinalizeSuppressed, true)))
      .orderBy(bookDockFiles.id);
  }

  /** The book that has this folder. */
  async bookIn(libraryId: number, folder: string): Promise<number | null> {
    const [book] = await this.db
      .select({ id: books.id })
      .from(books)
      .where(and(eq(books.libraryId, libraryId), eq(books.folderPath, folder)));
    return book?.id ?? null;
  }

  /** Which book each of these files is of, as far as the library knows them. */
  async ownersOf(paths: readonly string[]): Promise<Map<string, number>> {
    const rows = await this.db
      .select({ path: bookFiles.absolutePath, bookId: bookFiles.bookId })
      .from(bookFiles)
      .where(inArray(bookFiles.absolutePath, [...paths]));
    return new Map(rows.map(({ path, bookId }) => [path, bookId]));
  }

  async moveOf(dockFileId: number): Promise<Move | null> {
    const [move] = await this.db.select().from(dropMoves).where(eq(dropMoves.dockFileId, dockFileId));
    return move ?? null;
  }

  async moving(move: Move): Promise<void> {
    await this.db
      .insert(dropMoves)
      .values(move)
      .onConflictDoUpdate({ target: dropMoves.dockFileId, set: { files: move.files, drop: move.drop, isBack: move.isBack } });
  }

  async moved(dockFileId: number): Promise<void> {
    await this.db.delete(dropMoves).where(eq(dropMoves.dockFileId, dockFileId));
  }

  /** Leaves a cover that came with a recording where it is: the book has its own, and BookOrbit would delete this one. */
  async withoutSidecars(dockFileId: number): Promise<void> {
    await this.db.delete(bookDockUnitFiles).where(and(eq(bookDockUnitFiles.dockFileId, dockFileId), sql`${bookDockUnitFiles.role} <> 'content'`));
  }

  async told(marks: readonly string[]): Promise<Set<string>> {
    if (marks.length === 0) return new Set();
    const rows = await this.db
      .select({ mark: drops.mark })
      .from(drops)
      .where(inArray(drops.mark, [...marks]));
    return new Set(rows.map((row) => row.mark));
  }

  async tell(drop: NewDrop): Promise<void> {
    await this.db
      .insert(drops)
      .values(drop)
      .onConflictDoUpdate({ target: drops.mark, set: { ...drop, at: new Date() } });
  }

  /** The last ones. The link of a book that was put together with another leads there. */
  async recent(most: number): Promise<DropReport[]> {
    const present = (id: unknown) => sql`(select b.id from public.books b where b.id = ${id} and b.status = 'present')`;
    const { rows } = await this.db.execute<Record<string, unknown> & DropReport>(sql`
      select id, at, title, author, how, why, coalesce(${present(drops.bookId)}, ${present(drops.otherId)}) as "bookId"
      from ${drops} order by at desc, id desc limit ${most}`);
    return rows.map((row) => ({ ...row, at: new Date(row.at).toISOString() }));
  }

  /** Those still waiting for an answer, as long as both books are there. */
  async questions(most: number): Promise<DropQuestion[]> {
    const book = (id: unknown) => sql`(
      select json_build_object('id', b.id, 'title', coalesce(m.title, ''),
        'authors', array(select a.name from public.book_authors ba join public.authors a on a.id = ba.author_id where ba.book_id = b.id order by ba.display_order),
        'formats', array(select distinct lower(f.format) from public.book_files f where f.book_id = b.id and f.role = 'content' and f.format is not null))
      from public.books b left join public.book_metadata m on m.book_id = b.id where b.id = ${id} and b.status = 'present')`;
    const { rows } = await this.db.execute<Record<string, unknown> & DropQuestion>(sql`
      select * from (select ${drops.id} as id, ${book(drops.bookId)} as dropped, ${book(drops.otherId)} as other
        from ${drops} where ${drops.how} = 'asked' and ${drops.same} is null) asked
      where dropped is not null and other is not null order by id limit ${most}`);
    return rows;
  }

  async question(id: number): Promise<Drop | null> {
    const [row] = await this.db
      .select()
      .from(drops)
      .where(and(eq(drops.id, id), eq(drops.how, 'asked'), isNull(drops.same)));
    return row ?? null;
  }

  async answer(id: number, same: boolean): Promise<void> {
    await this.db.update(drops).set({ same }).where(eq(drops.id, id));
  }
}
