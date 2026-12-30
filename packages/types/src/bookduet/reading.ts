export type ReadingSpan = "week" | "month" | "year" | "all";

/**
 * Where reading was told from: "here" for this website and the devices that BookOrbit knows, "phone" for the app, "said"
 * for what the reader said by hand, or the format of a history, such as "kindle".
 */
export type ReadingSource = string;

/** A day of a week or a month, a month of a year, or a year. */
export interface ReadingBar {
  /** Its first day, as "2026-12-01". */
  on: string;
  readMinutes: number;
  heardMinutes: number;
  /** How many books were finished, by source. */
  finished: Record<ReadingSource, number>;
}

/** What a reader did in a time, here, on the phone and before BookDuet. */
export interface MyReading {
  finished: number;
  /** How many books the reader wants to finish this year. Only for this year, and only when they said so. */
  goal?: number;
  readMinutes: number;
  heardMinutes: number;
  /** Days in a row: until today, and the most there ever were. */
  streak: { now: number; best: number };
  /** By what was read here, as a history says nothing of pages. */
  pagesAnHour?: number;
  bars: ReadingBar[];
  /** Those with the most time. The last one, without a name, is all the others together. */
  genres: { name?: string; minutes: number }[];
  /** Those with the most books. */
  authors: { name: string; books: number; minutes: number }[];
  /** The books that the reader gave the most stars. */
  best: MyRatedBook[];
  /** Everything that the whole of the reader's reading comes from. */
  sources: ReadingSource[];
}

/** The last seven days, and how the year goes. */
export interface WeekAndGoal {
  minutes: number;
  /** In the seven days before. */
  before: number;
  /** Seven, today last. */
  days: { on: string; minutes: number }[];
  year: number;
  /** How many books were finished this year, and how many the reader wants to, when they said so. */
  finished: number;
  goal?: number;
  /** How many of them only a history tells of, the most first. */
  brought: { source: ReadingSource; books: number }[];
}

export interface MyRatedBook {
  title: string;
  author: string;
  stars: number;
  key?: string;
  cover?: string;
  /** The one in the library. */
  bookId?: number;
}

export interface ReadBook {
  title: string;
  author: string;
  source: ReadingSource;
  /** As "2026-12-18". Left out when nobody wrote down the day. */
  on?: string;
  minutes: number;
  stars?: number;
  key?: string;
  cover?: string;
  bookId?: number;
  /** Its number in the history it came from. The reader can put it right. */
  past?: number;
  /** What that history calls it, when it is something else. */
  inHistory?: { title: string; author: string };
}

export interface ReadBooks {
  books: ReadBook[];
  /** How many there are in all. */
  count: number;
  /** How many were finished in each month, as "2026-12", the last one first. "" for those without a day. */
  months: { month: string; books: number }[];
  /** Every year with a finished book, the last one first. */
  years: number[];
  sources: ReadingSource[];
}

/** A book that the reader read elsewhere: one the server knows, or only its name. */
export interface SaidBook {
  key?: string;
  title?: string;
  author?: string;
  finishedOn?: string | null;
  stars?: number | null;
}

/** What was wrong with a book of a history. */
export interface ReadBookChange {
  finishedOn?: string | null;
  stars?: number | null;
  /** The key of the book that it really is. */
  key?: string;
  /** False when the reader never read it. */
  counts?: boolean;
}
