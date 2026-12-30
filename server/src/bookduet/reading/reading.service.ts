import { Injectable } from '@nestjs/common';

import type { MyReading, ReadBooks, ReadingSpan, WeekAndGoal } from '@bookorbit/types';
import { principalCacheKey, type RequestUser } from '../../common/types/request-user';
import { ShelfService } from '../shelf/shelf.service';
import { genresOf, mainGenre } from '../works/genres';
import { keyOf } from '../works/work';
import { WorksService } from '../works/works.service';
import { Zone, type Sitting } from './days';
import { finishedIn, HERE, PHONE, readingOf, signalsOf, statsOf, weekOf, type Book, type Finish, type FinishedWish, type Signal } from './reading';
import { ReadingRepository } from './reading.repository';

/** All that somebody read: here, on the phone and before BookDuet. */
@Injectable()
export class ReadingService {
  /** What is being added up now. Several cards of Home ask for it at once. */
  private readonly running = new Map<string, ReturnType<ReadingService['add']>>();

  constructor(
    private readonly repository: ReadingRepository,
    private readonly works: WorksService,
    private readonly shelf: ShelfService,
  ) {}

  async stats(user: RequestUser, span: ReadingSpan, zone: string, source?: string): Promise<MyReading> {
    return statsOf((await this.of(user, zone)).reading, span, { source, goal: goalOf(user) });
  }

  async week(user: RequestUser, zone: string): Promise<WeekAndGoal> {
    return weekOf((await this.of(user, zone)).reading, goalOf(user));
  }

  async finished(user: RequestUser, zone: string, wish: FinishedWish): Promise<ReadBooks> {
    return finishedIn((await this.of(user, zone)).reading, wish);
  }

  /** What the reader's books say of their taste. */
  async signals(user: RequestUser, { afterChange = false } = {}): Promise<Signal[]> {
    // One that is being added up already may not have the change yet.
    const { reading, others } = await (afterChange ? this.add(user, 'UTC') : this.of(user, 'UTC'));
    return signalsOf(reading, others);
  }

  private of(user: RequestUser, zone: string): ReturnType<ReadingService['add']> {
    // One who comes with a key may see less.
    const who = principalCacheKey(user, `${user.id} ${zone}`);
    const there = this.running.get(who);
    if (there) return there;
    const adding = this.add(user, zone).finally(() => this.running.delete(who));
    this.running.set(who, adding);
    return adding;
  }

  private async add(user: RequestUser, name: string) {
    const { id } = user;
    const zone = new Zone(name);
    const [sessions, attempts, ticked, onPhone, marked, past, pastSittings, rated, owned] = await Promise.all([
      ...([this.repository.sessions(id), this.repository.attempts(id), this.repository.ticked(id), this.repository.onPhone(id)] as const),
      ...([this.repository.marked(id), this.repository.past(id), this.repository.pastSittings(id), this.repository.rated(id)] as const),
      this.shelf.owned(user),
    ]);
    const inLibrary = [...new Set([...sessions, ...attempts, ...ticked].flatMap(({ bookId }) => bookId ?? []))];
    const library = new Map((await this.repository.library(id, owned, inLibrary)).map((book) => [book.bookId, book]));
    const workIds = [...library.values(), ...onPhone, ...past, ...rated].flatMap(({ workId }) => workId ?? []).concat(marked);
    const [works, shelf] = await Promise.all([this.works.get(workIds), this.shelf.of(user, workIds)]);
    const stars = new Map(rated.map((each) => [each.workId, each.stars]));

    const books = new Map<string, Book>();
    const inShelf = (workId: number) => {
      const { title, author } = shelf.get(workId) ?? {};
      return title ? { title, author: author ?? '' } : undefined;
    };
    /** What is known of the work, under the name that it has in the library, or else where it was read. */
    const ofWork = (workId: number, called = inShelf(workId)): string => {
      const key = keyOf(workId);
      const work = works.get(workId);
      if (!books.has(key))
        books.set(key, {
          ...{ title: called?.title ?? work?.title ?? '', author: called?.author || (work?.author ?? '') },
          ...{
            genre: mainGenre(work?.genres ?? []),
            key,
            cover: work?.cover ?? undefined,
            bookId: shelf.get(workId)?.bookId,
            stars: stars.get(workId),
          },
        });
      return key;
    };
    const ofLibrary = (bookId: number): string => {
      const { workId, title, author, isSeen, stars: given } = library.get(bookId) ?? { title: null, author: null, workId: null };
      const called = { title: title ?? '', author: author ?? '' };
      if (workId) return ofWork(workId, title ? called : undefined);
      books.set(`b${bookId}`, { ...called, bookId: isSeen ? bookId : undefined, stars: given ?? undefined });
      return `b${bookId}`;
    };
    const ofAttempt = ({ id: attempt, bookId, title, authors }: (typeof attempts)[number]): string => {
      if (bookId) return ofLibrary(bookId);
      books.set(`a${attempt}`, { title: title ?? '', author: namesIn(authors) });
      return `a${attempt}`;
    };
    const ofPast = ({ workId, same, title, author, genres }: (typeof past)[number]): string => {
      if (workId) return ofWork(workId, inShelf(workId) ?? { title, author });
      if (!books.has(`p${same}`)) books.set(`p${same}`, { title, author, genre: mainGenre(genresOf(genres)) });
      return `p${same}`;
    };

    const dayOf = (at: Date | null) => at && zone.dayOf(at.getTime());
    const own: Finish[] = [
      ...attempts.map((each) => ({
        ...{ book: ofAttempt(each), source: HERE, on: each.on, stars: each.stars },
        ticked: each.origin === 'manual',
      })),
      ...ticked.map(({ bookId, at }) => ({ book: ofLibrary(bookId), source: HERE, on: dayOf(at), ticked: true, stars: null })),
      ...onPhone.map(({ workId, at, wasRead }) => ({ book: ofWork(workId), source: PHONE, on: dayOf(at), ticked: !wasRead, stars: null })),
      ...marked.map((workId) => ({ book: ofWork(workId), source: HERE, on: null, ticked: true, stars: null })),
    ];
    const sittings = sessions.map(({ bookId, heard, startedAt, endedAt, seconds, pages }): Sitting => ({
      ...{ book: ofLibrary(bookId), source: HERE, heard, startedAt, endedAt },
      millis: Math.min(seconds * 1000, endedAt - startedAt),
      ...(pages && pages > 0 ? { pages } : {}),
    }));
    const pastOf = new Map(past.map((each) => [each.id, { book: ofPast(each), source: each.source }]));
    const pastFinishes = past
      .filter(({ finished }) => finished)
      .map((each) => ({
        ...pastOf.get(each.id)!,
        on: each.finishedOn,
        ticked: false,
        stars: each.stars,
        past: each.id,
        called: { title: each.title, author: each.author },
      }));
    const reading = readingOf(
      {
        books,
        own: { finishes: own, sittings },
        past: { finishes: pastFinishes, sittings: pastSittings.map(({ past: from, ...sitting }) => ({ ...sitting, ...pastOf.get(from)! })) },
      },
      zone,
    );
    const others = [
      ...past.filter(({ finished }) => !finished).map((each) => ({ book: pastOf.get(each.id)!.book, stars: each.stars })),
      ...rated.filter(({ stars: given }) => given !== null).map((each) => ({ book: ofWork(each.workId), stars: each.stars })),
    ];
    return { reading, others };
  }
}

/** BookOrbit's own goal, which its dashboard has too. */
function goalOf({ settings }: RequestUser): number | undefined {
  const goal = Number((settings?.dashboardConfig as { readingGoal?: unknown } | undefined)?.readingGoal);
  return Number.isInteger(goal) && goal > 0 ? goal : undefined;
}

function namesIn(authors: string | null): string {
  try {
    return (JSON.parse(authors ?? '[]') as string[]).join(', ');
  } catch {
    return '';
  }
}
