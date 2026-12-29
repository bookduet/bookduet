import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, ne, sql, type SQL } from 'drizzle-orm';
import { AUDIO_FORMAT_LIST, type BookDockMetadata, type DropHow, type DropQuestion, type DropReport } from '@bookorbit/types';

import { DB } from '../../db/db.module';
import {
  bookDockFiles,
  bookDockUnitFiles,
  bookFiles,
  bookMerges,
  bookMetadata,
  books,
  libraryFolders,
  scanJobs,
  type BookDockFileRow,
} from '../../db/schema';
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
  /** All, when it names none. */
  allowedFormats: string[];
}

/** "Neil Gaiman, Terry Pratchett" are two, and "Taylor, Dennis" is one. */
export function people(authors: string): string[] {
  const parts = authors.split(/\s*[,;&/]\s*/).filter(Boolean);
  return parts.some((part) => !/\S\s+\S/.test(part)) ? authors.split(/\s*[;&/]\s*/).filter(Boolean) : parts;
}

/** Titles that only look like it, best first. The author's own books come on top of these. */
const MOST_ALIKE = 200;
const MOST_BY_AUTHOR = 2_000;
const AT_ONCE = 1_000;
/** The file a report is about, as marks.ts writes it. */
const PATH = sql`regexp_replace(${drops.mark}, '^([0-9]+ [0-9]+|failed) ', '')`;

@Injectable()
export class DropRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** The libraries that can have a text and a recording in one book. */
  async libraries(): Promise<Target[]> {
    const { rows } = await this.db.execute<Record<string, unknown> & Target>(sql`
      select distinct on (l.id) l.id, l.name, l.read_only as "readOnly", l.allowed_formats as "allowedFormats", f.id as "folderId", f.path
      from public.libraries l join public.library_folders f on f.library_id = l.id
      where l.organization_mode = 'book_per_folder' order by l.id, f.id`);
    return rows;
  }

  /** While a library is read for the first time, most of its books would be missed. */
  async isBeingRead(libraryId: number): Promise<boolean> {
    const running = and(eq(scanJobs.libraryId, libraryId), eq(scanJobs.status, 'running'));
    return (await this.db.select({ id: scanJobs.id }).from(scanJobs).where(running).limit(1)).length > 0;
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

  /** The files the library knows of a book. */
  async filesOf(bookId: number): Promise<string[]> {
    return (await this.db.select({ path: bookFiles.absolutePath }).from(bookFiles).where(eq(bookFiles.bookId, bookId))).map((file) => file.path);
  }

  async hasTitle(bookId: number): Promise<boolean> {
    const [book] = await this.db.select({ title: bookMetadata.title }).from(bookMetadata).where(eq(bookMetadata.bookId, bookId));
    return !!book?.title;
  }

  async call(bookId: number, { title, seriesName, seriesIndex }: BookDockMetadata): Promise<void> {
    await this.db.update(bookMetadata).set({ title, seriesName, seriesIndex }).where(eq(bookMetadata.bookId, bookId));
  }

  /** Which book each of these files is of, as far as the library knows them. */
  async ownersOf(paths: readonly string[]): Promise<Map<string, number>> {
    const rows = await this.db
      .select({ path: bookFiles.absolutePath, bookId: bookFiles.bookId })
      .from(bookFiles)
      .where(inArray(bookFiles.absolutePath, [...paths]));
    return new Map(rows.map(({ path, bookId }) => [path, bookId]));
  }

  /** Those that were begun, by what BookOrbit calls the dropped book. */
  async moves(): Promise<Map<number, Move>> {
    return new Map((await this.db.select().from(dropMoves)).map((move) => [move.dockFileId, move]));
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

  /** Covers and descriptions that somebody took out are not waited for. */
  async withoutFiles(dockFileId: number, paths: readonly string[]): Promise<void> {
    await this.db
      .delete(bookDockUnitFiles)
      .where(and(eq(bookDockUnitFiles.dockFileId, dockFileId), inArray(bookDockUnitFiles.absolutePath, [...paths])));
  }

  /** Those that nothing more is done about. */
  async told(marks: readonly string[]): Promise<Set<string>> {
    const told = new Set<string>();
    for (let from = 0; from < marks.length; from += AT_ONCE) {
      const some = and(inArray(drops.mark, marks.slice(from, from + AT_ONCE)), ne(drops.how, 'failed'));
      for (const { mark } of await this.db.select({ mark: drops.mark }).from(drops).where(some)) told.add(mark);
    }
    return told;
  }

  async tell(drop: NewDrop): Promise<void> {
    await this.db
      .insert(drops)
      .values(drop)
      .onConflictDoUpdate({ target: drops.mark, set: { ...drop, at: new Date() } });
  }

  async untell(mark: string): Promise<void> {
    await this.db.delete(drops).where(eq(drops.mark, mark));
  }

  /** The last of these. The link of a book that was put together with another leads there. */
  async reports(hows: readonly DropHow[], most: number): Promise<(DropReport & { mark: string })[]> {
    const { rows } = await this.db.execute<Record<string, unknown> & DropReport & { mark: string }>(sql`
      select d.id, d.at, d.title, d.author, d.why, d.mark, b.id as "bookId", case when d.how = 'asked' and m.source_book_id is not null then 'joined' else d.how end as how
      from ${drops} d
        left join ${bookMerges} m on m.source_book_id = d.book_id
        left join ${books} b on b.id = coalesce(m.target_book_id, d.book_id) and b.status = 'present'
      where d.how in ${[...hows]} order by d.at desc, d.id desc limit ${most}`);
    return rows.map((row) => ({ ...row, at: new Date(row.at).toISOString() }));
  }

  /** What wasn't filed, faults before second copies: the last that was said of each file. */
  async problems(most: number, from: number): Promise<(DropReport & { mark: string })[]> {
    const { rows } = await this.db.execute<Record<string, unknown> & DropReport & { mark: string }>(sql`
      select d.id, d.at, d.title, d.author, d.how, d.why, d.mark, b.id as "bookId"
      from (
        select distinct on (${PATH}) * from ${drops}
        where how in ('failed', 'broken', 'locked', 'there') order by ${PATH}, id desc
      ) d
        left join ${bookMerges} m on m.source_book_id = d.book_id
        left join ${books} b on b.id = coalesce(m.target_book_id, d.book_id) and b.status = 'present'
      order by d.how = 'there', d.at desc, d.id desc limit ${most} offset ${from}`);
    return rows.map((row) => ({ ...row, at: new Date(row.at).toISOString() }));
  }

  /** Those still waiting for an answer, as long as both books are there and the other hasn't got a recording since. */
  async questions(most: number): Promise<{ questions: DropQuestion[]; waiting: number }> {
    const isOpen = sql`d.how = 'asked'
      and (select count(*) from ${books} b where b.id in (d.book_id, d.other_id) and b.status = 'present') = 2
      and (select count(distinct f.book_id) from ${bookFiles} f
        where f.book_id in (d.book_id, d.other_id) and f.role = 'content' and lower(f.format) in ${[...AUDIO_FORMAT_LIST]}) < 2`;
    const book = (id: SQL) => sql`(
      select json_build_object('id', ${id}, 'title', coalesce((select m.title from public.book_metadata m where m.book_id = ${id}), ''),
        'authors', array(select a.name from public.book_authors ba join public.authors a on a.id = ba.author_id where ba.book_id = ${id} order by ba.display_order),
        'formats', array(select distinct lower(f.format) from public.book_files f where f.book_id = ${id} and f.role = 'content' and f.format is not null)))`;
    const [{ rows }, counted] = await Promise.all([
      this.db.execute<Record<string, unknown> & DropQuestion>(sql`
        select d.id, ${book(sql`d.book_id`)} as dropped, ${book(sql`d.other_id`)} as other from ${drops} d where ${isOpen} order by d.id limit ${most}`),
      this.db.execute<Record<string, unknown> & { waiting: number }>(sql`select count(*)::int as waiting from ${drops} d where ${isOpen}`),
    ]);
    return { questions: rows, waiting: counted.rows[0].waiting };
  }

  async question(id: number): Promise<Drop | null> {
    const [row] = await this.db
      .select()
      .from(drops)
      .where(and(eq(drops.id, id), eq(drops.how, 'asked')));
    return row ?? null;
  }

  async answer(id: number, same: boolean): Promise<void> {
    await this.db
      .update(drops)
      .set({ how: same ? 'joined' : 'own' })
      .where(eq(drops.id, id));
  }
}
