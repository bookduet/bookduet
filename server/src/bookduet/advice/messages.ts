import type { Reply } from '../info/info.service';
import type { FoundOffer } from '../info/info-source';

// What the server answers to the app: the other half of `Messages.kt`. docs/bookduet/api has a sample of each, which the
// tests of both sides read. A field without a value is left out.

export interface ScoreOf {
  key: string;
  score: number;
  ratings: number;
}

export interface Scores {
  scores: (ScoreOf | null)[];
  /** Which of them the sites are still asked about, by their place in the question. */
  looking: number[];
  /** The places of those that every site has answered about. Without a score nobody rated them, and no other place may say so. */
  settled: number[];
}

export interface Matches {
  matches: {
    book?: KnownBook;
    /** False asks the reader. */
    sure: boolean;
    /** The sites are still asked about it. */
    waiting?: true;
  }[];
}

export interface Sites {
  sites: { id: string; name: string; reply: Reply; at?: number }[];
}

export interface Library {
  on: boolean;
  done: number;
  all: number;
  daysLeft: number;
}

export interface ScoreDetails extends ScoreOf {
  typical: number;
  sources: { id: string; name: string; value: number; outOf: number; ratings: number; ours: number; address?: string }[];
  narrations: { narrator: string; score: number; ratings: number; minutes?: number; shop?: string }[];
}

export interface KnownBook {
  key: string;
  title: string;
  author: string;
  series?: string;
  number?: number;
  language?: string;
  year?: number;
  cover?: string;
  score?: number;
  ratings?: number;
  audio?: boolean;
  /** For children, and no book that others read too. */
  children?: boolean;
  minutes?: number;
  shops?: string[];
  /** What else it is called in this language, by which the app finds the reader's own. */
  names?: { title: string; author: string }[];
  because?: string[];
  themes?: string[];
}

export interface KnownAuthor {
  name: string;
  books: number;
  score?: number;
  /** Over all of their books. */
  ratings?: number;
}

export interface Found {
  books: KnownBook[];
  authors: KnownAuthor[];
  meant: KnownAuthor[];
}

export interface BookList {
  id: string;
  name: string;
  books: KnownBook[];
  updatedAt?: number;
  count: number;
}

export interface About {
  key: string;
  text?: string;
  genres: string[];
  pages?: number;
  year?: number;
  language?: string;
  alike: KnownBook[];
}

export interface Suggestions {
  rows: Row[];
  /** The genres found in the words that were sent. */
  genres?: string[];
}

export interface Row {
  id: string;
  kind: 'BecauseOf' | 'LovedInGenres' | 'Genre' | 'Short' | 'Pick' | 'NowAsAudio' | 'NewByAuthors' | 'FromListInShops';
  about?: string;
  books: KnownBook[];
}

export type Offer = Omit<FoundOffer, 'audio'>;

export interface InfoSourceShown {
  id: string;
  name: string;
  kind: 'Ratings' | 'Shop';
  on: boolean;
  unofficial?: boolean;
  narration?: boolean;
  reactionsOnly?: boolean;
  needsLogin?: boolean;
  signedIn?: boolean;
  /** Of a site that needs consent: whether it is asked about books in lists too. */
  lists?: boolean;
  countries?: string[];
}

type Said<T> = { [K in keyof T]?: T[K] | null };

/** Without the fields that say nothing. */
export function said<T extends object>(fields: Said<T>): T {
  return Object.fromEntries(Object.entries(fields).filter(([, value]) => value !== null && value !== undefined)) as T;
}
