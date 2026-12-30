import type { ShownBook } from "./discover";

/** What Home may have, by the names that the app has for the same. The last two are cards of BookOrbit. */
export const HOME_PARTS = [
  "Continue",
  "Week",
  "Pick",
  "Series",
  "BecauseOf",
  "Bestsellers",
  "Added",
  "Loved",
  "Wanted",
  "Authors",
  "Short",
  "Audio",
  "Passage",
  "Streak",
  "Challenge",
] as const;
export type HomePart = (typeof HOME_PARTS)[number];

/** As Home comes. The others wait to be added. */
export const HOME_AT_FIRST: readonly HomePart[] = HOME_PARTS.slice(0, 7);

/** Which bestsellers are on Home. */
export interface HomeList {
  country: string;
  id: string;
}

export interface HomeArrangement {
  /** From the top. Those that aren't in it are away. */
  parts: HomePart[];
  /** Left out until the reader chose one: then it is the first one of their country. */
  list?: HomeList;
}

/** How Home of the website is arranged. */
export interface MyHome extends HomeArrangement {
  /** What of it is on Home of the reader's phone, as far as it said. */
  onPhone?: HomePart[];
}

/** When a book that the reader is in was last open. */
export interface LastOpen {
  bookId: number;
  /** In milliseconds. */
  at: number;
  onPhone: boolean;
}

/** The part of a series that comes after the last one that was read. */
export interface NextPart {
  book: ShownBook;
  series: string;
  number: number;
  /** The title of the one before. */
  after: string;
}
