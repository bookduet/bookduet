import { plainTitle } from '../works/names';
import { looksForChildren } from './files/children';
import type { Day, FoundPast, FoundSitting } from './files/found';
import { grouped } from './files/grouped';
import { LIMITS } from './files/limits';
import { sameOf } from './same';

// What a book of a history becomes here, and what is kept when the same history is brought again. The app has the same
// in NewerFile.kt and Histories.kt.

/**
 * The format of what the reader said by hand, one by one. It is in the statistics and among the finished books, and not
 * shown as a history.
 */
export const SAID = 'said';

/** A book of a history. */
export interface Past {
  /** What the same book is known by when the history comes again. */
  same: string;
  title: string;
  author: string;
  isbn: string | null;
  series: string | null;
  genres: string[];
  startedOn: Day | null;
  finishedOn: Day | null;
  finished: boolean;
  opened: boolean;
  stars: number | null;
  minutes: number | null;
  forChildren: boolean;
}

export interface Brought {
  past: Past;
  sittings: FoundSitting[];
}

/** One that is here already, with what the reader said of it. */
export interface Kept extends Brought {
  counts: boolean;
}

type When = Pick<FoundSitting, 'heard' | 'startedAt' | 'endedAt'>;

const DAY = 86_400_000;
/** With so many of the old books a file is the whole history. */
const ALMOST_WHOLE = 0.9;

/** The books of a file by their `same`: one that is there twice is one book. */
export function booksOf(found: readonly FoundPast[], now = Date.now()): Map<string, Brought> {
  const books = found
    .filter(({ title }) => title.trim())
    .map((book) => ({ past: pastOf(book, now), sittings: book.sittings.filter(wasPossible(now)) }));
  return new Map(
    [...grouped(books, ({ past }) => past.same)].map(([same, all]) => [
      same,
      { past: all.map(({ past }) => past).reduce(both), sittings: apart(all.flatMap(({ sittings }) => sittings)) },
    ]),
  );
}

function pastOf(book: FoundPast, now: number): Past {
  // Postgres keeps no zero character in a text.
  const short = (text: string) => text.replaceAll('\0', '').trim().slice(0, LIMITS.letters);
  // Somewhere the next day has begun already.
  const last = new Date(now + DAY).toISOString().slice(0, 10);
  const known = (day: Day | null) => (day && day <= last ? day : null);
  const [title, author] = [plainTitle(short(book.title), book.series), short(book.author)];
  const finished = book.finished || book.finishedOn !== null;
  return {
    ...{ same: sameOf(title, author), title, author, isbn: book.isbn, series: book.series && short(book.series), genres: book.genres.map(short) },
    ...{ startedOn: known(book.startedOn), finishedOn: known(book.finishedOn), finished, stars: book.stars, minutes: book.minutes },
    opened: book.opened || finished || book.startedOn !== null,
    forChildren: looksForChildren(author, [...book.kinds, ...book.genres]),
  };
}

/** What was read tomorrow, or for days on end, never was. */
export const wasPossible =
  (now: number) =>
  ({ startedAt, endedAt, millis }: FoundSitting) =>
    startedAt >= 1 && startedAt <= now && endedAt - startedAt <= DAY && millis >= 1 && millis <= endedAt - startedAt;

/** What counts until the reader says otherwise: what they read or began, unless it looks like a child's. */
export const countsAtFirst = ({ forChildren, opened, finished, stars }: Past) => !forChildren && (opened || finished || stars !== null);

/** A newer file has most of the older one's books. */
export function isSameHistory(old: readonly string[], books: ReadonlyMap<string, unknown>): boolean {
  return old.length > 0 && old.filter((same) => books.has(same)).length * 2 >= Math.min(old.length, books.size);
}

/** Whether both have the same books, and say the same of each. */
export function isEqual(some: readonly Kept[], others: readonly Kept[]): boolean {
  const said = (books: readonly Kept[]) =>
    books
      .map(({ past, counts, sittings }) => {
        const { title, author, isbn, series, genres, startedOn, finishedOn, finished, opened, stars, minutes, forChildren } = past;
        const times = sittings.map(({ heard, startedAt, endedAt, millis }) => [heard, startedAt, endedAt, millis].join(' ')).sort();
        const read = [startedOn, finishedOn, finished, opened, stars, minutes];
        return JSON.stringify([title, author, isbn, series, genres, forChildren, counts, ...read, ...times]);
      })
      .sort()
      .join('\n');
  return some.length === others.length && said(some) === said(others);
}

/** Whether the file says all that is known, unless it is of a kind that knows less: then what it doesn't say was wrong. */
function isWhole(old: readonly Kept[], books: ReadonlyMap<string, Brought>): boolean {
  const all = [...books.values()];
  const knows = (is: (book: Brought) => boolean) => all.filter(is).length * 2 >= old.filter(is).length;
  return (
    all.some(({ past }) => past.finishedOn !== null) &&
    old.filter(({ past }) => books.has(past.same)).length >= old.length * ALMOST_WHOLE &&
    knows(({ sittings }) => sittings.length > 0) &&
    (['finishedOn', 'startedOn', 'minutes'] as const).every((what) => knows(({ past }) => past[what] !== null))
  );
}

/** What there is after `books` came to the `old` ones, and which of these are no longer there. The reader's choices stay. */
export function renewed(old: readonly Kept[], books: ReadonlyMap<string, Brought>): { kept: Kept[]; gone: string[] } {
  const whole = isWhole(old, books);
  const before = new Map(old.map((each) => [each.past.same, each]));
  const hasStars = [...books.values()].some(({ past }) => past.stars !== null);
  const kept = [...books].map(([same, book]): Kept => {
    const there = before.get(same);
    if (!there) return { ...book, counts: countsAtFirst(book.past) };
    const past = whole ? { ...both(there.past, book.past), ...only(book.past, hasStars) } : both(there.past, book.past);
    // What is there stays, also when a new one began earlier and was at the same time.
    const sittings = whole ? book.sittings : [...there.sittings, ...besides(there.sittings, book.sittings)];
    // Unless the reader decided, it goes by what is known of the book now.
    const counts = there.counts === countsAtFirst(there.past) ? countsAtFirst(past) : there.counts;
    return { past, counts, sittings };
  });
  return { kept, gone: whole ? [...before.keys()].filter((same) => !books.has(same)) : [] };
}

const only = ({ startedOn, finishedOn, finished, opened, stars, minutes }: Past, hasStars: boolean) => ({
  ...{ startedOn, finishedOn, finished, opened, minutes },
  ...(hasStars ? { stars } : {}),
});

/** Both know the same book: a second edition in the file, or the same history a year later. */
function both(old: Past, now: Past): Past {
  const days = (what: 'startedOn' | 'finishedOn') => [old[what], now[what]].flatMap((day) => day ?? []).sort();
  return {
    ...now,
    author: now.author || old.author,
    isbn: old.isbn ?? now.isbn,
    series: now.series ?? old.series,
    genres: now.genres.length > 0 ? now.genres : old.genres,
    startedOn: days('startedOn')[0] ?? null,
    finishedOn: days('finishedOn').at(-1) ?? null,
    finished: old.finished || now.finished,
    opened: old.opened || now.opened,
    stars: now.stars ?? old.stars,
    minutes: old.minutes === null && now.minutes === null ? null : Math.max(old.minutes ?? 0, now.minutes ?? 0),
    forChildren: old.forChildren || now.forChildren,
  };
}

/** Those of `more` that were at another time than all that are `there`, in their order. Reading and listening are apart. */
export function besides<T extends When>(there: readonly When[], more: readonly T[]): T[] {
  const inOrder = <S extends When>(all: readonly S[], heard: boolean) =>
    all.filter((each) => each.heard === heard).sort((a, b) => a.startedAt - b.startedAt);
  return [false, true].flatMap((heard) => {
    const old = inOrder(there, heard);
    let at = 0;
    return inOrder(more, heard).filter((each) => {
      while (at < old.length && old[at].endedAt <= each.startedAt) at++;
      return at === old.length || old[at].startedAt >= each.endedAt;
    });
  });
}

/** Without those that were at the same time as one that began earlier: they are the same reading, told twice. */
export function apart<T extends When>(sittings: readonly T[]): T[] {
  return [...grouped(sittings, ({ heard }) => heard).values()].flatMap((all) => {
    const kept: T[] = [];
    for (const each of [...all].sort((a, b) => a.startedAt - b.startedAt)) if (each.startedAt >= (kept.at(-1)?.endedAt ?? 0)) kept.push(each);
    return kept;
  });
}
