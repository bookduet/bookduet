import { Inject, Injectable } from '@nestjs/common';
import { and, eq, isNull, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import { bookMetadata, books, readingAttempts, readingSessions, userBookRatings, userBookStatus } from '../../db/schema';
import { isAmong } from '../db/among';
import type { Db } from '../db/db';
import { histories, libraryWorks, marks, pastBooks, pastSittings, places, stars, works } from '../db/schema';
import { CALLED } from '../shelf/called';
import { isSeen, type Owned } from '../shelf/owned';

/** The work that this one turned out to be, if it did. */
const REAL = sql<number>`coalesce(${works.sameAs}, ${works.id})`;
const millisOf = (column: typeof readingSessions.startedAt | typeof readingSessions.endedAt) =>
  sql<number>`(extract(epoch from ${column}) * 1000)::float8`;
const STARS = (row: typeof userBookRatings | typeof readingAttempts) => sql<number | null>`coalesce(${row.ratingExact}, ${row.rating})::float8`;

/** What is known of a reader's reading: by BookOrbit, by the phone and by the histories. */
@Injectable()
export class ReadingRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** Reading and listening here, and on what BookOrbit takes reading from. */
  sessions(userId: number) {
    return this.db
      .select({
        ...{ bookId: readingSessions.bookId, heard: sql<boolean>`${readingSessions.sessionType} <> 'read'` },
        ...{ startedAt: millisOf(readingSessions.startedAt), endedAt: millisOf(readingSessions.endedAt), seconds: readingSessions.durationSeconds },
        pages: sql<number | null>`least(${readingSessions.progressDelta}, 100) / 100 * ${bookMetadata.pageCount}`,
      })
      .from(readingSessions)
      .leftJoin(bookMetadata, eq(bookMetadata.bookId, readingSessions.bookId))
      .where(
        and(
          eq(readingSessions.userId, userId),
          sql`${readingSessions.durationSeconds} > 0`,
          sql`${readingSessions.endedAt} > ${readingSessions.startedAt}`,
        ),
      );
  }

  /** Each time that a book was finished here. Some of the books are no longer there. */
  attempts(userId: number) {
    return this.db
      .select({
        ...{ id: readingAttempts.id, bookId: readingAttempts.bookId, on: readingAttempts.endedOn, stars: STARS(readingAttempts) },
        ...{ origin: readingAttempts.origin, title: readingAttempts.bookTitleSnapshot, authors: readingAttempts.bookAuthorsSnapshot },
      })
      .from(readingAttempts)
      .where(and(eq(readingAttempts.userId, userId), eq(readingAttempts.outcome, 'completed'), isNull(readingAttempts.deletedAt)))
      .orderBy(readingAttempts.id);
  }

  /** Books that are read, though nobody knows of a time that they were. */
  ticked(userId: number) {
    return this.db
      .select({ bookId: userBookStatus.bookId, at: userBookStatus.finishedAt })
      .from(userBookStatus)
      .where(
        and(
          ...[eq(userBookStatus.userId, userId), eq(userBookStatus.status, 'read')],
          sql`not exists (select 1 from ${readingAttempts} a where a.user_id = ${userId} and a.book_id = ${userBookStatus.bookId}
            and a.outcome = 'completed' and a.deleted_at is null)`,
        ),
      );
  }

  /** What was finished on the phone. Without a place in it the reader only said so. */
  onPhone(userId: number) {
    return this.db
      .select({
        workId: REAL,
        at: sql<Date>`min(${places.seenAt})`.mapWith(places.seenAt),
        wasRead: sql<boolean>`exists (select 1 from ${places} p where p.user_id = ${userId} and p.work_id = ${places.workId} and p.kind <> 'finished' and p.fraction > 0)`,
      })
      .from(places)
      .innerJoin(works, eq(works.id, places.workId))
      .where(and(eq(places.userId, userId), eq(places.kind, 'finished'), sql`${places.fraction} > 0`))
      .groupBy(REAL, places.workId);
  }

  /** What the reader marked as read, without a day. */
  async marked(userId: number): Promise<number[]> {
    const rows = await this.db
      .select({ workId: REAL })
      .from(marks)
      .innerJoin(works, eq(works.id, marks.workId))
      .where(and(eq(marks.userId, userId), eq(marks.mark, 'Read')));
    return rows.map(({ workId }) => workId);
  }

  private readonly counting = (userId: number) => and(eq(histories.userId, userId), histories.done, pastBooks.counts);

  /** The books of the histories that count, those of the first history first. */
  past(userId: number) {
    return this.db
      .select({
        ...{ id: pastBooks.id, source: histories.format, same: pastBooks.same, title: pastBooks.title, author: pastBooks.author },
        ...{
          genres: pastBooks.genres,
          finished: pastBooks.finished,
          finishedOn: pastBooks.finishedOn,
          stars: pastBooks.stars,
          workId: sql<number | null>`${REAL}`,
        },
      })
      .from(pastBooks)
      .innerJoin(histories, eq(histories.id, pastBooks.historyId))
      .leftJoin(works, eq(works.id, pastBooks.workId))
      .where(this.counting(userId))
      .orderBy(histories.id, pastBooks.id);
  }

  pastSittings(userId: number) {
    return this.db
      .select({
        ...{ past: pastSittings.pastId, heard: pastSittings.heard, startedAt: pastSittings.startedAt },
        ...{ endedAt: pastSittings.endedAt, millis: pastSittings.millis },
      })
      .from(pastSittings)
      .innerJoin(pastBooks, eq(pastBooks.id, pastSittings.pastId))
      .innerJoin(histories, eq(histories.id, pastBooks.historyId))
      .where(this.counting(userId));
  }

  /** What the library knows of these books, and whether the reader still sees them. */
  async library(userId: number, owned: Owned, ids: readonly number[]) {
    if (ids.length === 0) return [];
    return this.db
      .select({
        ...{ bookId: books.id, ...CALLED, isSeen: sql<boolean>`${isSeen(owned, this.db)}`, stars: STARS(userBookRatings) },
        workId: sql<
          number | null
        >`(select coalesce(w.same_as, w.id) from ${libraryWorks} l join ${works} w on w.id = l.work_id where l.book_id = ${books.id})`,
      })
      .from(books)
      .leftJoin(bookMetadata, eq(bookMetadata.bookId, books.id))
      .leftJoin(userBookRatings, and(eq(userBookRatings.bookId, books.id), eq(userBookRatings.userId, userId)))
      .where(isAmong(books.id, ids));
  }

  /** The stars that the reader gave books themselves, by their works. Those in the library count more, and are last. */
  async rated(userId: number): Promise<{ workId: number; stars: number | null }[]> {
    const given = await this.db
      .select({ workId: REAL, stars: stars.stars, at: stars.at })
      .from(stars)
      .innerJoin(works, eq(works.id, stars.workId))
      .where(eq(stars.userId, userId))
      .orderBy(stars.at);
    const inLibrary = await this.db
      .select({ workId: REAL, stars: STARS(userBookRatings), at: userBookRatings.updatedAt })
      .from(userBookRatings)
      .innerJoin(libraryWorks, eq(libraryWorks.bookId, userBookRatings.bookId))
      .innerJoin(works, eq(works.id, libraryWorks.workId))
      .where(eq(userBookRatings.userId, userId))
      .orderBy(userBookRatings.updatedAt);
    // A rating that was taken back in the library stays there without stars. It counts unless stars were given since.
    const last = new Map(given.map(({ workId, at }) => [workId, at]));
    const takenBack = inLibrary.filter(({ workId, stars, at }) => stars === null && at >= (last.get(workId) ?? at));
    return [...given, ...takenBack, ...inLibrary.filter((each) => each.stars !== null)];
  }
}
