import { createHash } from 'node:crypto';

import type { Liking } from '@bookorbit/types';
import { said } from '../advice/messages';
import type { Day, FoundSitting } from '../history/files/found';
import { LIMITS } from '../history/files/limits';
import { wasPossible, type Kept } from '../history/past';
import { sameOf } from '../history/same';

// What the app and the server say to each other so that both have the same history, taste and stars: the other half of
// `Messages.kt`, from `SharedNow` on.

export interface SharedNow {
  id: string;
  taste: { words: string; likes: Liking[]; never: Liking[]; popular: number };
  histories: { id: number; format: string; digest: string }[];
  removed: number[];
  said: string;
  opinions: string;
}

export interface SharedBook {
  title: string;
  author: string;
  finished: boolean;
  opened: boolean;
  forChildren: boolean;
  counts: boolean;
  genres: string[];
  sittings: FoundSitting[];
  isbn?: string | null;
  series?: string | null;
  startedOn?: Day | null;
  finishedOn?: Day | null;
  stars?: number | null;
  minutes?: number | null;
  key?: string | null;
}

export interface SharedHistory {
  format: string;
  name: string;
  buys: boolean;
  books: SharedBook[];
  digest?: string;
  based?: string;
}

export interface SharedAs {
  digest: string;
  id?: number;
}

export interface Opinion {
  key: string;
  isOut: boolean;
  stars?: number | null;
  title?: string;
  author?: string;
}

export interface Opinions {
  books: Opinion[];
  keys?: (string | null)[];
}

/** For what is small enough to be made anew each time. */
export const digestOf = (what: unknown): string => createHash('sha256').update(JSON.stringify(what)).digest('hex');

export function sharedBookOf({ past, counts, sittings }: Kept, key?: string): SharedBook {
  const { title, author, isbn, series, genres, startedOn, finishedOn, finished, opened, stars, minutes, forChildren } = past;
  return said<SharedBook>({
    ...{ title, author, isbn, series, genres, startedOn, finishedOn, finished, opened, stars, minutes, forChildren, counts, key },
    sittings: sittings.map(({ startedAt, endedAt, millis, heard }) => ({ startedAt, endedAt, millis, heard })),
  });
}

/** Taken as it is, as the app has made of a file what we would have. */
export function keptOf(book: SharedBook, now: number): Kept {
  const [title, author] = [short(book.title), short(book.author)];
  return {
    past: {
      ...{ same: sameOf(title, author), title, author, isbn: book.isbn ? short(book.isbn) : null, series: book.series ? short(book.series) : null },
      ...{ genres: book.genres.map(short), startedOn: book.startedOn ?? null, finishedOn: book.finishedOn ?? null },
      ...{ finished: book.finished, opened: book.opened, stars: book.stars ?? null, minutes: book.minutes ?? null },
      forChildren: book.forChildren,
    },
    counts: book.counts,
    sittings: book.sittings.filter(wasPossible(now)),
  };
}

/** Postgres keeps no zero character in a text. */
const short = (text: string) => text.replaceAll('\0', '').trim().slice(0, LIMITS.letters);
