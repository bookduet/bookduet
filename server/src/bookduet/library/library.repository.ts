import { Inject, Injectable } from '@nestjs/common';
import { eq, sql, type SQL } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { libraryBooks, libraryWorks, switches } from '../db/schema';
import type { Asked } from '../works/works.service';

const SWITCH = 'library';

const ISBN = sql`coalesce(m.isbn13, m.isbn10)`;
const AUTHOR = sql`(select a.name from public.book_authors ba join public.authors a on a.id = ba.author_id
  where ba.book_id = b.id order by ba.display_order, ba.author_id limit 1)`;
/** All that a work is found by, in one short word. */
const CALLED = sql`md5(concat_ws('|', m.title, ${AUTHOR}, ${ISBN}, m.language))`;

/** Which books of BookOrbit's libraries were looked up. */
@Injectable()
export class LibraryRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** Those nobody looked up yet. */
  next(most: number): Promise<{ id: number; book: Asked }[]> {
    return this.books(sql`not exists (select from ${libraryBooks} l where l.book_id = b.id)`, most);
  }

  /** Those of which nobody knows yet which work they are, or that were changed since. */
  unlinked(most: number): Promise<{ id: number; book: Asked; called: string }[]> {
    return this.books(sql`not exists (select from ${libraryWorks} l where l.book_id = b.id and l.at >= greatest(m.updated_at, b.updated_at))`, most);
  }

  /** Forgets the works of books whose name is another now. A renamed author changes no date of the books. */
  async unlinkRenamed(): Promise<void> {
    await this.db.execute(sql`
      delete from ${libraryWorks} l using public.books b join public.book_metadata m on m.book_id = b.id
      where l.book_id = b.id and l.called <> ${CALLED}`);
  }

  async link(links: readonly (typeof libraryWorks.$inferInsert)[]): Promise<void> {
    if (links.length === 0) return;
    await this.db
      .insert(libraryWorks)
      .values([...links])
      .onConflictDoUpdate({
        target: libraryWorks.bookId,
        set: { workId: sql`excluded.work_id`, called: sql`excluded.called`, at: sql`excluded.at` },
      });
  }

  /** The newest first, as those are what people come to read. */
  private async books(which: SQL, most: number): Promise<{ id: number; book: Asked; called: string }[]> {
    type Named = { id: number; title: string; author: string | null; isbn: string | null; language: string | null; called: string };
    const { rows } = await this.db.execute<Named>(sql`
      select b.id, m.title, ${ISBN} as isbn, m.language, ${AUTHOR} as author, ${CALLED} as called
      from public.books b join public.book_metadata m on m.book_id = b.id
      where b.status = 'present' and m.title <> '' and ${which}
      order by b.id desc limit ${most}`);
    return rows.map(({ id, title, author, isbn, language, called }) => ({ id, book: { title, author: author ?? '', isbn, language }, called }));
  }

  async done(bookIds: readonly number[]): Promise<void> {
    if (bookIds.length === 0) return;
    await this.db
      .insert(libraryBooks)
      .values(bookIds.map((bookId) => ({ bookId })))
      .onConflictDoNothing();
  }

  async counts(): Promise<{ done: number; all: number }> {
    const { rows } = await this.db.execute<{ done: number; all: number }>(sql`
      select count(l.book_id)::int as done, count(*)::int as all
      from public.books b join public.book_metadata m on m.book_id = b.id left join ${libraryBooks} l on l.book_id = b.id
      where b.status = 'present' and m.title <> ''`);
    return rows[0];
  }

  async isOn(): Promise<boolean> {
    const [row] = await this.db.select().from(switches).where(eq(switches.name, SWITCH));
    return row?.on ?? true;
  }

  async turn(on: boolean): Promise<void> {
    await this.db.insert(switches).values({ name: SWITCH, on }).onConflictDoUpdate({ target: switches.name, set: { on } });
  }
}
