import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, sql } from 'drizzle-orm';

import type { BookMark } from '@bookorbit/types';
import { DB } from '../../db/db.module';
import { bookMetadata, books, userBookStatus } from '../../db/schema';
import { isAmong } from '../db/among';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { libraryScores, libraryWorks, marks, places, scoredLibraries, websites, works } from '../db/schema';
import { ranked, shown, worth, type Counted } from '../score/order';
import { CALLED } from './called';
import { isSeen, type Owned } from './owned';

/** The work that this one turned out to be, if it did. */
/** Postgres takes at most 65,535 values in one question. */
const AT_ONCE = 5000;

const real = sql<number>`coalesce(${works.sameAs}, ${works.id})`;
/** These works, and those that turned out to be one of them. */
const among = (ids: readonly number[]) => sql`(${isAmong(works.id, ids)} or ${isAmong(works.sameAs, ids)})`;

/** Which works are in the libraries, and what the reader did with them. */
@Injectable()
export class ShelfRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** The books that are these works, as far as the reader may see them. */
  async copies(userId: number, owned: Owned, ids: readonly number[]) {
    if (ids.length === 0) return [];
    return this.db
      .select({ workId: real, bookId: books.id, status: userBookStatus.status, ...CALLED })
      .from(libraryWorks)
      .innerJoin(works, eq(works.id, libraryWorks.workId))
      .innerJoin(books, eq(books.id, libraryWorks.bookId))
      .leftJoin(bookMetadata, eq(bookMetadata.bookId, books.id))
      .leftJoin(userBookStatus, and(eq(userBookStatus.bookId, books.id), eq(userBookStatus.userId, userId)))
      .where(and(among(ids), isSeen(owned, this.db)))
      .orderBy(books.id);
  }

  /** What the reader said of them, the last word last. */
  async marks(userId: number, ids: readonly number[]) {
    if (ids.length === 0) return [];
    return this.db
      .select({ workId: real, mark: marks.mark })
      .from(marks)
      .innerJoin(works, eq(works.id, marks.workId))
      .where(and(eq(marks.userId, userId), among(ids)))
      .orderBy(marks.at);
  }

  /** Those that the reader finished on a phone. */
  async finished(userId: number, ids: readonly number[]): Promise<Set<number>> {
    if (ids.length === 0) return new Set();
    const rows = await this.db
      .select({ workId: real })
      .from(places)
      .innerJoin(works, eq(works.id, places.workId))
      .where(and(eq(places.userId, userId), eq(places.kind, 'finished'), sql`${places.fraction} > 0`, among(ids)));
    return new Set(rows.map((row) => row.workId));
  }

  async mark(userId: number, workIds: readonly number[], mark: BookMark | null): Promise<void> {
    if (workIds.length === 0) return;
    await this.db.transaction(async (tx) => {
      // Also what was said of it under the key it had before.
      const same = tx.select({ id: works.id }).from(works).where(among(workIds));
      await tx.delete(marks).where(and(eq(marks.userId, userId), inArray(marks.workId, same)));
      if (!mark) return;
      const now = { mark, at: new Date() };
      for (let at = 0; at < workIds.length; at += AT_ONCE) {
        await tx
          .insert(marks)
          .values(workIds.slice(at, at + AT_ONCE).map((workId) => ({ userId, workId, ...now })))
          .onConflictDoUpdate({ target: [marks.userId, marks.workId], set: now });
      }
    });
  }

  /** The works of these books. A book that the reader may not see has none. */
  async worksOf(owned: Owned, bookIds: readonly number[]): Promise<Map<number, number>> {
    if (bookIds.length === 0) return new Map();
    const rows = await this.db
      .select({ workId: real, bookId: books.id })
      .from(libraryWorks)
      .innerJoin(works, eq(works.id, libraryWorks.workId))
      .innerJoin(books, eq(books.id, libraryWorks.bookId))
      .where(and(isAmong(books.id, bookIds), isSeen(owned, this.db)));
    return new Map(rows.map((row) => [row.bookId, row.workId]));
  }

  async scored(userId: number): Promise<{ at: Date; counted: string } | null> {
    const [row] = await this.db.select().from(scoredLibraries).where(eq(scoredLibraries.userId, userId));
    return row ?? null;
  }

  /** The scores of every book of the libraries. Who may see which is asked where they are shown. */
  async score(userId: number, counted: readonly Counted[], name: string): Promise<void> {
    const which = sql`${works.id} in (select coalesce(own.same_as, own.id) from ${libraryWorks} l join ${works} own on own.id = l.work_id)`;
    await this.db.transaction(async (tx) => {
      await tx.execute(sql`select pg_advisory_xact_lock(hashtext('bookduet.scores'), ${userId}::int)`);
      await tx.delete(libraryScores).where(eq(libraryScores.userId, userId));
      await tx.execute(sql`
        with ${ranked(counted, which)}, rated as (select r.work_id, r.ratings, ${shown(sql`r.above`)} as score from ranked r)
        insert into ${libraryScores} (user_id, book_id, score, ratings, worth)
        select ${userId}::int, l.book_id, r.score, r.ratings, ${worth(sql`r.score`, sql`r.ratings`)}
        from rated r join ${works} own on own.id = r.work_id or own.same_as = r.work_id join ${libraryWorks} l on l.work_id = own.id`);
      const now = { at: new Date(), counted: name };
      await tx
        .insert(scoredLibraries)
        .values({ userId, ...now })
        .onConflictDoUpdate({ target: scoredLibraries.userId, set: now });
    });
  }

  async forgetDeleted(): Promise<void> {
    await forgetDeleted(this.db, marks, libraryScores, scoredLibraries, websites);
    await this.db.execute(sql`delete from ${libraryWorks} where book_id not in (select id from public.books)`);
  }
}
