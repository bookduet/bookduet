import { Inject, Injectable } from '@nestjs/common';
import { eq, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { libraryBooks, switches } from '../db/schema';
import type { Asked } from '../works/works.service';

const SWITCH = 'library';

/** Which books of BookOrbit's libraries were looked up. */
@Injectable()
export class LibraryRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** The newest first, as those are what people come to read. */
  async next(most: number): Promise<{ id: number; book: Asked }[]> {
    const { rows } = await this.db.execute<{ id: number; title: string; author: string | null; isbn: string | null; language: string | null }>(sql`
      select b.id, m.title, coalesce(m.isbn13, m.isbn10) as isbn, m.language,
        (select a.name from public.book_authors ba join public.authors a on a.id = ba.author_id
          where ba.book_id = b.id order by ba.display_order, ba.author_id limit 1) as author
      from public.books b join public.book_metadata m on m.book_id = b.id
      where b.status = 'present' and m.title <> '' and not exists (select from ${libraryBooks} l where l.book_id = b.id)
      order by b.id desc limit ${most}`);
    return rows.map(({ id, title, author, isbn, language }) => ({ id, book: { title, author: author ?? '', isbn, language } }));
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
