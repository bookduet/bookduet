import type { MyReading, ReadBook, ReadBooks, ReadingBar, ReadingSource, ReadingSpan, WeekAndGoal } from '@bookorbit/types';
import type { Day } from '../history/files/found';
import { grouped } from '../history/files/grouped';
import { apart, besides, SAID } from '../history/past';
import { plainText } from '../history/same';
import { byDay, dayAt, numberOf, streakIn, type Part, type Sitting, type Zone } from './days';

// All reading of one reader as one: what was read here and on the phone, and what the histories tell.

/** Where a finish or a sitting comes from when no history told it. */
export const HERE = 'here';
export const PHONE = 'phone';

/** What is shown of a book. */
export interface Book {
  title: string;
  author: string;
  genre?: string;
  key?: string;
  cover?: string;
  bookId?: number;
  /** What the reader gave it themselves, whatever a history says. Null when they took that back. */
  stars?: number | null;
}

/** That a book was finished, as one source tells it. */
export interface Finish {
  book: string;
  source: ReadingSource;
  on: Day | null;
  /** The reader only ticked it: the day may be the one of the tick. */
  ticked: boolean;
  stars: number | null;
  /** Its number in the history that tells it. */
  past?: number;
  /** What that history calls the book. */
  called?: { title: string; author: string };
}

export interface Reading {
  books: ReadonlyMap<string, Book>;
  finishes: readonly Finish[];
  parts: readonly Part[];
  today: Day;
}

/** What each source tells, before it is one. */
export interface Told {
  books: ReadonlyMap<string, Book>;
  /** Of here and the phone. */
  own: { finishes: readonly Finish[]; sittings: readonly Sitting[] };
  /** Of the histories, the first one first. */
  past: { finishes: readonly Finish[]; sittings: readonly Sitting[] };
}

export function readingOf({ books, own, past }: Told, zone: Zone, now = Date.now()): Reading {
  const wasRead = new Set(own.sittings.map(({ book }) => book));
  const finishes = [...grouped([...own.finishes, ...past.finishes], ({ book }) => book).values()].flatMap((all) => once(all, wasRead));
  const parts = byDay([...own.sittings, ...apart(besides(own.sittings, past.sittings))], zone);
  return { books, finishes, parts, today: zone.dayOf(now) };
}

const isOwn = ({ source }: Finish) => source === HERE || source === PHONE;

/**
 * One book may be finished here, on the phone and in two histories, and it is one book all the same. What the reader
 * did here says it best, unless they only ticked what a history knows the day of.
 */
function once(all: readonly Finish[], wasRead: ReadonlySet<string>): Finish[] {
  const own = all.filter(isOwn);
  const dated = all.filter((each) => !isOwn(each) && each.on);
  const history = dated[0] ?? all.find((each) => !isOwn(each));
  const stars = all.find((each) => each.stars !== null)?.stars ?? null;
  const read = own.filter((each) => !each.ticked || (each.source === HERE && wasRead.has(each.book)));
  // Somebody may read a book here twice, and the phone tells the same as the website.
  const here = read.filter((each) => each.source === HERE && each.on);
  if (here.length > 0) return apartByDay(here).map((each) => ({ ...each, stars: each.stars ?? stars }));
  const [first] = [...read.filter((each) => each.on), ...dated, ...own.filter((each) => each.on), history, ...own].filter((each) => !!each);
  return [{ ...first, stars }];
}

const apartByDay = (all: readonly Finish[]) => [...new Map(all.map((each) => [each.on, each])).values()];

/** From how many stars a book is one of the best, and how many of each are shown. */
const GOOD = 4;
const MOST = { genres: 4, authors: 5, best: 4 };
/** Pages an hour go by the last 30 days. */
const LATELY = 30;

/** The days of a span up to today, and what each bar of it begins with. */
export function spanOf(span: ReadingSpan, today: Day, first: Day): { from: Day; bars: Day[] } {
  const [year, month] = [Number(today.slice(0, 4)), Number(today.slice(5, 7))];
  const from = { week: dayAt(numberOf(today) - 6), month: `${today.slice(0, 7)}-01`, year: `${year}-01-01`, all: `${first.slice(0, 4)}-01-01` }[span];
  const days = span === 'week' ? 7 : new Date(Date.UTC(year, month, 0)).getUTCDate();
  const bars = {
    week: () => Array.from({ length: days }, (_, at) => dayAt(numberOf(from) + at)),
    month: () => Array.from({ length: days }, (_, at) => dayAt(numberOf(from) + at)),
    year: () => Array.from({ length: 12 }, (_, at) => `${year}-${String(at + 1).padStart(2, '0')}-01`),
    all: () => Array.from({ length: year - Number(from.slice(0, 4)) + 1 }, (_, at) => `${Number(from.slice(0, 4)) + at}-01-01`),
  }[span]();
  return { from, bars };
}

const minutesIn = (parts: readonly { millis: number }[]) => Math.round(parts.reduce((sum, { millis }) => sum + millis, 0) / 60_000);

export function statsOf(reading: Reading, span: ReadingSpan, { source, goal }: { source?: ReadingSource; goal?: number } = {}): MyReading {
  const { books, today } = reading;
  const isMeant = (each: { source: ReadingSource }) => !source || each.source === source;
  const [parts, finishes] = [reading.parts.filter(isMeant), reading.finishes.filter(isMeant)];
  const days = [...parts.map(({ day }) => day), ...finishes.flatMap(({ on }) => on ?? [])];
  const { from, bars } = spanOf(
    span,
    today,
    days.reduce((first, day) => (day < first ? day : first), today),
  );
  // Somewhere the reader finished a book tomorrow: it is in no bar yet.
  const isIn = (day: Day | null) => day !== null && day >= from && day <= today;
  const [read, done] = [parts.filter(({ day }) => isIn(day)), finishes.filter(({ on }) => (span === 'all' && on === null) || isIn(on))];
  const pages = pagesAnHour(parts, today);
  return {
    ...{
      finished: done.length,
      readMinutes: minutesIn(read.filter(({ heard }) => !heard)),
      heardMinutes: minutesIn(read.filter(({ heard }) => heard)),
    },
    ...(span === 'year' && !source && goal ? { goal } : {}),
    streak: streakIn(parts, today),
    ...(pages ? { pagesAnHour: pages } : {}),
    bars: barsOf(bars, read, done),
    genres: genresOf(read, books),
    authors: authorsOf(read, done, books),
    best: bestOf(done, books),
    sources: sourcesOf(reading),
  };
}

const DAYS = 7;

export function weekOf({ parts, finishes, today }: Reading, goal?: number): WeekAndGoal {
  const [last, year] = [numberOf(today), today.slice(0, 4)];
  const byDays = grouped(parts, ({ day }) => day);
  const daysTo = (end: number) => Array.from({ length: DAYS }, (_, at) => dayAt(end - DAYS + 1 + at));
  const all = (days: readonly Day[]) => minutesIn(days.flatMap((day) => byDays.get(day) ?? []));
  const [now, before] = [daysTo(last), daysTo(last - DAYS)];
  const done = finishes.filter(({ on }) => on?.startsWith(year) && on <= today);
  const brought = grouped(
    done.filter((each) => !isOwn(each) && each.source !== SAID),
    ({ source }) => source,
  );
  return {
    ...{ minutes: all(now), before: all(before), days: now.map((on) => ({ on, minutes: all([on]) })) },
    ...{ year: Number(year), finished: done.length, ...(goal ? { goal } : {}) },
    brought: [...brought].map(([source, { length: books }]) => ({ source, books })).sort((a, b) => b.books - a.books),
  };
}

const sourcesOf = ({ parts, finishes }: Reading) => [...new Set([...parts, ...finishes].map(({ source }) => source))].sort();

function barsOf(bars: readonly Day[], parts: readonly Part[], finishes: readonly Finish[]): ReadingBar[] {
  // The last bar that begins no later.
  const barOf = (day: Day) => bars.findLast((on) => on <= day);
  const [read, done] = [grouped(parts, ({ day }) => barOf(day)), grouped(finishes, ({ on }) => (on ? barOf(on) : undefined))];
  return bars.map((on) => {
    const inIt = read.get(on) ?? [];
    const finished = [...grouped(done.get(on) ?? [], ({ source }) => source)].map(([source, all]) => [source, all.length]);
    return {
      ...{ on, readMinutes: minutesIn(inIt.filter(({ heard }) => !heard)), heardMinutes: minutesIn(inIt.filter(({ heard }) => heard)) },
      finished: Object.fromEntries(finished) as Record<ReadingSource, number>,
    };
  });
}

function pagesAnHour(parts: readonly Part[], today: Day): number | undefined {
  const lately = parts.filter(({ day, heard, pages }) => !heard && (pages ?? 0) > 0 && numberOf(day) > numberOf(today) - LATELY);
  const millis = lately.reduce((sum, part) => sum + part.millis, 0);
  return millis > 0 ? Math.round((lately.reduce((sum, { pages }) => sum + pages!, 0) * 3_600_000) / millis) : undefined;
}

function genresOf(parts: readonly Part[], books: Reading['books']): MyReading['genres'] {
  const all = [...grouped(parts, ({ book }) => books.get(book)?.genre)].map(([name, its]) => ({ name, minutes: minutesIn(its) }));
  const named = all.filter(({ name, minutes }) => name && minutes > 0).sort((a, b) => b.minutes - a.minutes);
  const shown = named.slice(0, MOST.genres);
  const rest = all.filter((each) => !shown.includes(each)).reduce((sum, { minutes }) => sum + minutes, 0);
  return rest > 0 ? [...shown, { minutes: rest }] : shown;
}

function authorsOf(parts: readonly Part[], finishes: readonly Finish[], books: Reading['books']): MyReading['authors'] {
  const nameOf = ({ book }: { book: string }) => plainText(books.get(book)?.author ?? '');
  const [read, done] = [grouped(parts, nameOf), grouped(finishes, nameOf)];
  return [...new Set([...done.keys(), ...read.keys()])]
    .filter(Boolean)
    .map((name) => {
      const one = (done.get(name) ?? read.get(name))![0].book;
      return { name: books.get(one)!.author, books: new Set(done.get(name)?.map(({ book }) => book)).size, minutes: minutesIn(read.get(name) ?? []) };
    })
    .sort((a, b) => b.books - a.books || b.minutes - a.minutes || (a.name < b.name ? -1 : 1))
    .slice(0, MOST.authors);
}

function bestOf(finishes: readonly Finish[], books: Reading['books']): MyReading['best'] {
  const rated = new Map(
    finishes.flatMap((finish) => {
      const stars = starsOf(finish, books);
      return stars && stars >= GOOD ? [[finish.book, { finish, stars }] as const] : [];
    }),
  );
  return [...rated.values()]
    .sort((a, b) => b.stars - a.stars || ((a.finish.on ?? '') < (b.finish.on ?? '') ? 1 : -1))
    .slice(0, MOST.best)
    .map(({ finish, stars }) => ({ ...shownOf(books.get(finish.book)!), stars }));
}

const starsOf = ({ book, stars }: { book: string; stars: number | null }, books: Reading['books']) => {
  const given = books.get(book)?.stars;
  return (given === undefined ? stars : given) ?? undefined;
};
const shownOf = ({ title, author, key, cover, bookId }: Book) => ({ title, author, key, cover, bookId });

/** What the history calls it, when it is shown under another name. */
const otherName = ({ called }: Finish, { title, author }: Book) =>
  called && (called.title !== title || called.author !== author) ? called : undefined;

/** What a book says of the reader's taste. */
export interface Signal extends Book {
  stars?: number;
  finished: boolean;
  /** When it was finished. */
  at?: number;
}

/** Each book once: the finished ones, and the `others` that the reader began or gave stars. The strongest signs first. */
export function signalsOf({ books, finishes }: Reading, others: readonly { book: string; stars: number | null }[]): Signal[] {
  const last = new Map<string, Finish>();
  for (const finish of finishes) if ((last.get(finish.book)?.on ?? '') <= (finish.on ?? '')) last.set(finish.book, finish);
  const done = [...last.values()].map((finish): Signal => ({
    ...{ ...books.get(finish.book)!, stars: starsOf(finish, books), finished: true, at: finish.on ? Date.parse(finish.on) : undefined },
  }));
  const rest = [...new Map(others.filter(({ book }) => !last.has(book)).map((each) => [each.book, each])).values()];
  const begun = rest.map((each): Signal => ({ ...books.get(each.book)!, stars: starsOf(each, books), finished: false }));
  return [...done, ...begun].sort((a, b) => Number(!!b.stars) - Number(!!a.stars) || (b.at ?? 0) - (a.at ?? 0));
}

/** How many finished books are shown at once. */
export const PAGE = 100;

export interface FinishedWish {
  text?: string;
  year?: number;
  source?: ReadingSource;
  skip?: number;
}

/** The finished books, the last one first. Those without a day are at the end. */
export function finishedIn(reading: Reading, { text, year, source, skip = 0 }: FinishedWish): ReadBooks {
  const { books, parts } = reading;
  const words = plainText(text ?? '')
    .split(' ')
    .filter(Boolean);
  const isCalled = ({ book, called }: Finish) => {
    const { title, author } = books.get(book)!;
    const name = plainText([title, author, called?.title, called?.author].join(' '));
    return words.every((word) => name.includes(word));
  };
  const found = reading.finishes
    .filter((each) => (!source || each.source === source) && (!year || each.on?.startsWith(String(year))) && isCalled(each))
    .sort((a, b) => ((a.on ?? '') === (b.on ?? '') ? 0 : (a.on ?? '') < (b.on ?? '') ? 1 : -1));
  const minutes = grouped(parts, ({ book }) => book);
  const months = grouped(found, ({ on }) => on?.slice(0, 7) ?? '');
  return {
    books: found.slice(skip, skip + PAGE).map((finish): ReadBook => ({
      ...shownOf(books.get(finish.book)!),
      ...{ source: finish.source, on: finish.on ?? undefined, stars: starsOf(finish, books), past: finish.past },
      inHistory: otherName(finish, books.get(finish.book)!),
      minutes: minutesIn(minutes.get(finish.book) ?? []),
    })),
    count: found.length,
    months: [...months].map(([month, all]) => ({ month, books: all.length })),
    years: [...new Set(reading.finishes.flatMap(({ on }) => (on ? Number(on.slice(0, 4)) : [])))].sort((a, b) => b - a),
    sources: sourcesOf(reading),
  };
}
