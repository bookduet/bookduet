import type { ShownBook } from "./discover";
import type { BroughtHistory } from "./history";

export type LikingKind = "Genre" | "Author" | "Theme";

/** Something that a reader likes, or never wants to see. */
export interface Liking {
  kind: LikingKind;
  name: string;
}

/** What a reader said of their taste, and what shapes it besides. */
export interface MyTaste {
  /** In their own words, in any language. */
  words: string;
  likes: Liking[];
  never: Liking[];
  /** How much popular books are preferred: from 0, not at all, to 3, above all. */
  popular: number;
  /** Those that were brought, the last one first. */
  histories: BroughtHistory[];
  /** How many books are kept out of it. */
  keptOut: number;
}

export type TasteChange = Partial<Pick<MyTaste, "words" | "likes" | "never" | "popular">>;

/** A book that shapes no suggestion: the reader said "Not for me", or left it out of a history. */
export interface KeptOutBook {
  title: string;
  author: string;
  key?: string;
  /** Its number in the history it was left out of. */
  past?: number;
  cover?: string;
  bookId?: number;
}

export interface KeptOutBooks {
  books: KeptOutBook[];
  /** How many there are in all. */
  count: number;
}

export type SuggestedRowKind = "BecauseOf" | "LovedInGenres" | "Genre" | "Short" | "Pick" | "NowAsAudio" | "NewByAuthors" | "FromListInShops";

/** Why a book is one for this reader. Empty when nothing is known of them, or when it isn't. */
export interface Why {
  /** Books and authors that the reader likes, for which it is suggested. */
  because?: string[];
  /** Genres and themes that it shares with them. */
  themes?: string[];
  /** When it is suggested for its author: how many books by them the reader read and liked. */
  likedByAuthor?: number;
}

export interface SuggestedBook extends ShownBook, Why {}

export interface SuggestedRow {
  id: string;
  kind: SuggestedRowKind;
  /** The book or the genres that the row is about. */
  about?: string;
  books: SuggestedBook[];
}

export interface ForYou {
  /** How many books of the reader the suggestions come from. */
  from: number;
  rows: SuggestedRow[];
}
