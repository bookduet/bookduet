/** What a reader did with a book, whether or not the library has it. */
export type BookMark = "Want" | "Read" | "Never";

/** A book in a list of the website, the reader's own or not. */
export interface ShownBook {
  key: string;
  title: string;
  author: string;
  series?: string;
  number?: number;
  language?: string;
  year?: number;
  cover?: string;
  /** Out of 5, from every site that counts. Left out when nobody rated it. */
  score?: number;
  ratings?: number;
  audio?: boolean;
  minutes?: number;
  /** The ids of its genres. */
  genres: string[];
  /** The one in the library. */
  bookId?: number;
  state?: "Yours" | "Reading" | "Read";
  mark?: BookMark;
}

export interface GenreChoice {
  id: string;
  name: string;
}

export interface Bestsellers {
  country: string;
  lists: BestsellerList[];
  /** False when a shop didn't answer in time: then there may be more. */
  isAll: boolean;
}

export interface BestsellerList {
  id: string;
  name: string;
  /** In milliseconds. */
  updatedAt: number;
  /** Whether it is a list of recordings. */
  audio: boolean;
  /** By how well and by how many they are rated, not in the order of the shop: those nobody rated come last. */
  books: (ShownBook & { place: number })[];
}

export interface BestRated {
  books: ShownBook[];
  /** How many there are in all. */
  count: number;
}

export interface BestAuthors {
  authors: { name: string; books: number; score?: number; ratings?: number }[];
}

export interface SiteRating {
  id: string;
  name: string;
  value: number;
  outOf: number;
  ratings: number;
  /** The same on our scale. */
  ours: number;
  address?: string;
}

export interface BookRatings {
  score: number;
  ratings: number;
  sources: SiteRating[];
}

/** The page of a book that the library may not have. */
export interface BookPage {
  book: ShownBook;
  text?: string;
  genres: GenreChoice[];
  pages?: number;
  ratings: BookRatings | null;
  alike: ShownBook[];
}

/** A shop, or a place that gives it away. */
export interface BookOffer {
  name: string;
  address: string;
  audio: boolean;
  isFree: boolean;
  price?: string;
  /** Whether the file can be read elsewhere: always, when the publisher didn't lock it, or never. */
  rights: "Kept" | "KeptIfUnprotected" | "TheirAppOnly";
}

export interface BookOffers {
  offers: BookOffer[];
  /** False when a shop didn't answer in time: then there may be more. */
  isAll: boolean;
}

export interface LibraryScore {
  bookId: number;
  score: number;
  ratings: number;
}

export interface WebsiteChoice {
  /** In lists, on covers and on the pages of books. */
  showsRatings: boolean;
  /** Where the reader's app said it is, or else their browser. Null when neither did. */
  country: string | null;
  /** A program that downloads books is set up on the server, so asking for a book can lead to one. */
  takesRequests: boolean;
}

/** A site that rates books or lists bestsellers. */
export interface RatingSource {
  id: string;
  name: string;
  isOn: boolean;
  rates: boolean;
  hasLists: boolean;
  /** It never agreed to be asked, so it is off until somebody turns it on. */
  isUnofficial: boolean;
  /** Whether an unofficial one is asked about books in lists too, not only about the one that is open. */
  isForLists: boolean;
  ratesNarration: boolean;
  needsKey: boolean;
  hasKey: boolean;
}

export interface RatingSources {
  sources: RatingSource[];
  /** Looking up every book of the library ahead. */
  library: { on: boolean; done: number; all: number; daysLeft: number };
}
