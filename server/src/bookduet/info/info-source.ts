import type { Name } from '../works/names';
import type { Told } from '../works/work';

// What a site must do to tell something about books. It returns the site's own numbers; `score` makes scores of them.

/** The book somebody asks about, with every name and number known for it. */
export interface Wanted {
  names: Name[];
  authors?: string[];
  /** The one the reader has comes first. */
  isbns: string[];
  language: string | null;
  /** What this site calls it, when it was found there before. */
  id: string | null;
}

/** A book on the site. Leave out what it doesn't say. */
export interface Found extends Told {
  /** The average on the site's own scale. */
  value?: number | null;
  outOf?: number;
  ratings?: number;
  /** How many read, shelved or reacted to it. */
  readers?: number | null;
  /** The page a reader can open. */
  address?: string;
  narrations?: FoundNarration[];
}

export interface FoundNarration {
  id: string;
  narrator: string;
  value: number;
  outOf: number;
  ratings: number;
  minutes?: number | null;
  shop?: string;
}

export interface FoundList {
  id: string;
  name: string;
  /** Whether it is a list of recordings. */
  audio?: boolean;
  books: Found[];
}

export interface FoundOffer {
  shop: string;
  name: string;
  address: string;
  audio?: boolean;
  /** As the shop writes it. Left out when it has to be looked at there. */
  price?: string;
  rights: 'Kept' | 'KeptIfUnprotected' | 'TheirAppOnly';
  title?: string;
  narrator?: string;
  minutes?: number;
}

/** What to search for: any words, or everything by an author. */
export type Search = { text: string } | { author: string };

/** How a source reaches its site. It keeps the pace, waits no longer than allowed and never opens a private address. */
export interface Ask {
  /** Two capital letters: where the reader is, or chose for this source. */
  country: string;
  /** The reader's own key, when there is one. */
  token: string | null;
  /** The reader has just this book open, so a second request for its text is fine. */
  opened: boolean;
  /** Null when the site has no such page. */
  text(address: string, options?: AskOptions): Promise<string | null>;
  json<T>(address: string, options?: AskOptions): Promise<T | null>;
  /** The lines of a large file, packed or not. */
  lines(address: string): AsyncIterable<string>;
}

export interface AskOptions {
  headers?: Record<string, string>;
  /** Sent as JSON in a POST. */
  body?: unknown;
}

export interface InfoSource {
  /** Stored with everything it says, so it never changes. */
  readonly id: string;
  readonly name: string;
  /** What the site allows, and where it says so. */
  readonly about: string;
  /** A source of facts alone is always on and shown nowhere. */
  readonly kind: 'Ratings' | 'Shop' | 'Facts';
  /** For a site that doesn't want this: what turning it on means. It stays off until a reader agrees. */
  readonly askFirst?: string;
  readonly needsLogin?: boolean;
  readonly narration?: boolean;
  /** Gives the books away: a page that it names is where to get one. */
  readonly isFree?: boolean;
  /** Counts readers and gives no score. */
  readonly reactionsOnly?: boolean;
  /** Where it is of use. Left out for everywhere. */
  readonly countries?: readonly string[];
  /** Whether its ratings differ from country to country. */
  readonly perCountry?: boolean;
  /** Whether it makes a second request for a book someone opens: see [Ask.opened]. */
  readonly saysMoreOpened?: boolean;
  /** The least time between two requests, and the most in a day. */
  readonly pace: { everyMs: number; perDay?: number };
  /** How many days what it says stays true enough. */
  readonly keepsDays: number;

  /** What it says of one book. Null when it isn't there, or when it isn't surely the same book. */
  find?(book: Wanted, ask: Ask): Promise<Found | null>;
  search?(search: Search, ask: Ask): Promise<Found[]>;
  /** The books its readers find alike to one of its own, by its id. */
  alike?(id: string, ask: Ask): Promise<Found[]>;
  lists?(ask: Ask): Promise<FoundList[]>;
  /** Where to buy it. Made without a request when the shop has no lawful way to be asked. */
  offers?(book: Wanted, ask: Ask): Promise<FoundOffer[]> | FoundOffer[];
  /** A file the site offers for this, read now and then instead of asking book by book. Gives the books worth knowing at once. */
  readonly file?: { readonly everyDays: number; read(ask: Ask): AsyncIterable<Found[]> };
}

/** Throw one when the site answers with something else than an answer. The caller waits, tries again later and logs it. */
export class SiteProblem extends Error {
  constructor(
    /** It wants a pause, it doesn't want us, it can't be understood, or it isn't time to ask it yet. */
    readonly kind: 'busy' | 'refused' | 'broken' | 'later',
    message: string,
    /** How long it asked us to stay away. */
    readonly waitMs?: number,
  ) {
    super(message);
    this.name = 'SiteProblem';
  }
}
