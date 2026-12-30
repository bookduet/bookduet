import { Inject, Injectable } from '@nestjs/common';
import { and, desc, eq, inArray, isNull, or, sql, type SQL } from 'drizzle-orm';
import { alias } from 'drizzle-orm/pg-core';

import type { HomeArrangement } from '@bookorbit/types';
import { DB } from '../../db/db.module';
import {
  audiobookProgress,
  authors,
  bookAuthors,
  bookFiles,
  bookMetadata,
  books,
  bookSeries,
  bookSeriesMemberships,
  readingProgress,
  userBookStatus,
} from '../../db/schema';
import { isAmong } from '../db/among';
import type { Db } from '../db/db';
import { libraryWorks, marks, places, shares, websites, works } from '../db/schema';
import { CALLED } from '../shelf/called';
import { isSeen, type Owned } from '../shelf/owned';

/** The work that a book was taken for. `works` is the one that this turned out to be. */
const taken = alias(works, 'taken');
const NOT_BEGUN = or(isNull(userBookStatus.status), inArray(userBookStatus.status, ['unread', 'want_to_read']));

/** A book of the library. Its work is null when its title says nothing. */
export interface OwnBook {
  bookId: number;
  workId: number | null;
  title: string | null;
  author: string | null;
  authorId: number | null;
  /** When the reader last said something of it. */
  wantedAt: Date | null;
}

/** What Home asks the library, and how each reader arranged it. */
@Injectable()
export class HomeRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  async arrangement(userId: number): Promise<HomeArrangement | null> {
    const [row] = await this.db.select({ home: websites.home }).from(websites).where(eq(websites.userId, userId));
    return row?.home ?? null;
  }

  /** What Home on the reader's phone is made of. Null when no phone said so. */
  async onPhone(userId: number): Promise<string[] | null> {
    const [row] = await this.db.select({ home: shares.home }).from(shares).where(eq(shares.userId, userId));
    return row?.home ?? null;
  }

  async arrange(userId: number, home: HomeArrangement): Promise<void> {
    await this.db.insert(websites).values({ userId, home }).onConflictDoUpdate({ target: websites.userId, set: { home } });
  }

  /** The books that came last, the last one first. */
  added(userId: number, owned: Owned, most: number): Promise<OwnBook[]> {
    return this.own(userId, owned).orderBy(desc(books.addedAt), desc(books.id)).limit(most);
  }

  /** Everybody who wrote a book of the library. */
  writers(): Promise<{ id: number; name: string }[]> {
    return this.db.select({ id: authors.id, name: authors.name }).from(authors);
  }

  /** The books that the reader didn't begin by these authors: by their numbers among the works, or in the library. */
  unreadBy(userId: number, owned: Owned, authorIds: readonly number[], writerIds: readonly number[]): Promise<OwnBook[]> {
    const inLibrary = sql`exists (select 1 from ${bookAuthors} a where a.book_id = ${books.id} and a.author_id = any(${sql.param(writerIds)}::int[]))`;
    return this.own(userId, owned, and(or(isAmong(works.authorId, authorIds), inLibrary), NOT_BEGUN));
  }

  /** The books in these series that the reader didn't begin: by what a site says, or by what the library does. */
  unreadIn(userId: number, owned: Owned, keys: readonly string[], seriesIds: readonly number[]): Promise<OwnBook[]> {
    const inLibrary = sql`exists (select 1 from ${bookSeriesMemberships} m where m.book_id = ${books.id} and m.series_id = any(${sql.param(seriesIds)}::int[]))`;
    return this.own(userId, owned, and(or(sql`${works.seriesKeys} && ${sql.param(keys)}::text[]`, inLibrary), NOT_BEGUN));
  }

  /** The series that the library knows. */
  series(): Promise<{ id: number; name: string }[]> {
    return this.db.select({ id: bookSeries.id, name: bookSeries.name }).from(bookSeries).where(eq(bookSeries.kind, 'books'));
  }

  /** Where the library has these books in its series. */
  numbers(bookIds: readonly number[]): Promise<{ bookId: number; name: string; number: number }[]> {
    return this.db
      .select({ bookId: bookSeriesMemberships.bookId, name: bookSeries.name, number: sql<number>`${bookSeriesMemberships.seriesIndex}::float8` })
      .from(bookSeriesMemberships)
      .innerJoin(bookSeries, eq(bookSeries.id, bookSeriesMemberships.seriesId))
      .where(
        and(
          isAmong(bookSeriesMemberships.bookId, bookIds),
          eq(bookSeries.kind, 'books'),
          sql`${bookSeriesMemberships.seriesIndex} is not null and coalesce(${bookSeriesMemberships.seriesUnit}, 'volume') = 'volume'`,
        ),
      )
      .orderBy(bookSeriesMemberships.bookId, bookSeriesMemberships.displayOrder);
  }

  /** The books of the library that the reader wants to read. */
  shelved(userId: number, owned: Owned): Promise<OwnBook[]> {
    return this.own(userId, owned, eq(userBookStatus.status, 'want_to_read'));
  }

  /** What the reader said they want to read, whether or not the library has it. */
  marked(userId: number): Promise<{ workId: number; at: Date }[]> {
    return this.db
      .select({ workId: sql<number>`coalesce(${works.sameAs}, ${works.id})`, at: marks.at })
      .from(marks)
      .innerJoin(works, eq(works.id, marks.workId))
      .where(and(eq(marks.userId, userId), eq(marks.mark, 'Want')));
  }

  /** When the books that the reader is in were last open on a phone, and when anywhere. */
  lastOpen(userId: number, owned: Owned): Promise<{ bookId: number; anywhere: Date | null; onPhone: Date | null }[]> {
    const read = sql`select max(${readingProgress.lastReadAt}) from ${readingProgress} join ${bookFiles} on ${bookFiles.id} = ${readingProgress.bookFileId}
      where ${readingProgress.userId} = ${userId} and ${bookFiles.bookId} = ${books.id}`;
    const heard = sql`select ${audiobookProgress.updatedAt} from ${audiobookProgress} where ${audiobookProgress.userId} = ${userId} and ${audiobookProgress.bookId} = ${books.id}`;
    const onPhone = sql`select max(${places.seenAt}) from ${places} join ${works} on ${works.id} = ${places.workId}
      join ${libraryWorks} on ${libraryWorks.bookId} = ${books.id} join ${works} own on own.id = ${libraryWorks.workId}
      where ${places.userId} = ${userId} and ${places.kind} <> 'finished' and coalesce(${works.sameAs}, ${works.id}) = coalesce(own.same_as, own.id)`;
    return this.db
      .select({
        bookId: books.id,
        anywhere: sql<Date | null>`greatest((${read}), (${heard}))`.mapWith(places.seenAt),
        onPhone: sql<Date | null>`(${onPhone})`.mapWith(places.seenAt),
      })
      .from(userBookStatus)
      .innerJoin(books, eq(books.id, userBookStatus.bookId))
      .where(and(eq(userBookStatus.userId, userId), inArray(userBookStatus.status, ['reading', 'rereading']), isSeen(owned, this.db)));
  }

  private own(userId: number, owned: Owned, which?: SQL) {
    return this.db
      .select({
        ...{ bookId: books.id, workId: works.id, authorId: works.authorId, ...CALLED },
        wantedAt: userBookStatus.updatedAt,
      })
      .from(books)
      .leftJoin(bookMetadata, eq(bookMetadata.bookId, books.id))
      .leftJoin(libraryWorks, eq(libraryWorks.bookId, books.id))
      .leftJoin(taken, eq(taken.id, libraryWorks.workId))
      .leftJoin(works, eq(works.id, sql`coalesce(${taken.sameAs}, ${taken.id})`))
      .leftJoin(userBookStatus, and(eq(userBookStatus.bookId, books.id), eq(userBookStatus.userId, userId)))
      .where(and(isSeen(owned, this.db), which))
      .$dynamic();
  }
}
