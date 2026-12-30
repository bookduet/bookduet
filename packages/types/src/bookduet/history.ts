import type { ShownBook } from "./discover";

/** A reading history that was brought here. */
export interface BroughtHistory {
  id: number;
  /** The id of the format or the site it came from, such as "kindle". */
  format: string;
  /** What the reader called the file, or the name of their profile. */
  name: string;
  /** When it came last. In milliseconds. */
  at: number;
  /** Whether the reader has said what counts. Nothing of it counts before. */
  isDone: boolean;
  books: number;
  counting: number;
  /** Whether the app brought it. */
  isFromPhone: boolean;
}

export type HistoryGroup = "Read" | "Started" | "Children" | "Unopened";

export interface HistoryDetails extends BroughtHistory {
  /** Whether a book in it that was never opened was bought. Other histories have lists of wishes instead. */
  buys: boolean;
  groups: { group: HistoryGroup; books: number; counting: number }[];
}

export type HistoryOrder = "date" | "title" | "author" | "time";

export interface HistoryBook {
  id: number;
  title: string;
  author: string;
  group: HistoryGroup;
  counts: boolean;
  isFinished: boolean;
  /** As "2025-05-03". */
  finishedOn?: string;
  stars?: number;
  /** How long it was read or heard. */
  minutes?: number;
  cover?: string;
  /** The one in the library. */
  bookId?: number;
}

export interface HistoryBooks {
  books: HistoryBook[];
  /** How many there are in all. */
  count: number;
}

/** What became of a history. */
export interface HistoryOutcome extends BroughtHistory {
  finished: number;
  hours: number;
  /** The year of the first book or of the first reading. */
  since?: number;
  /** Of those that count: how many the server knows, isn't sure of, and has only the name of. */
  found: number;
  unsure: number;
  unknown: number;
}

/** A book of a history, and the one it may be. */
export interface UnsureBook {
  id: number;
  title: string;
  author: string;
  finishedOn?: string;
  maybe: ShownBook;
}

/** Which column of a table is what, by their numbers from 0. */
export interface HistoryColumns {
  title: number;
  author: number | null;
  stars: number | null;
  /** The most stars there are. */
  outOf: number;
  finished: number | null;
  /** Whether 3/5/2025 is the third of May. */
  dayFirst: boolean;
  isbn: number | null;
}

/** A table that no format has: the reader says what is in it. */
export interface HistoryTable {
  columns: string[];
  rows: number;
  /** The first row, to show what is in each column. */
  first: string[];
  guess: HistoryColumns;
  /** For each column of numbers what they may be out of. */
  scales: Record<number, number[]>;
  /** The columns with days that can be read in two orders. */
  eitherOrder: number[];
}

/** What was in a file: histories by their ids, the largest first, or a table to be explained. */
export type CameHistory = { histories: number[] } | { table: HistoryTable };

/** A public profile on a site. */
export interface HistoryProfile {
  id: string;
  name: string;
  /** How many books they rated. */
  books: number;
}

/** What is wrong with a file, or with asking a site. */
export type HistoryFault = "not-a-history" | "empty" | "damaged" | "too-large" | "unreachable" | "wrong-key";
