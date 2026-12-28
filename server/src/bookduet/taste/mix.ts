import { STEP, type Score } from '../score/score';

// Which books suit a reader, and why. Everything here is a pure function of what the reader said and of what is known of
// the books. `worth.test.ts` shows that it finds more of what people went on to read than a list of popular books does.

/** A book as far as choosing needs to know it. */
export interface Choice {
  id: number;
  /** One for all spellings of a name. Empty when nobody knows who wrote it. */
  author: string;
  series: string | null;
  number: number | null;
  /** The weightiest first. */
  genres: string[];
  /** What readers of a site find like it, the nearest first. */
  alike: number[];
  /** Themes the reader named that are in it. */
  themes: string[];
  /** How many steps more people read it than a usual book. */
  readers: number;
  /** How good it is at least, in steps above a usual book. */
  safe: number;
  /** As the reader is shown it. Null when nobody rated it. */
  rated: Pick<Score, 'score' | 'ratings'> | null;
}

/** From -1, hated, to 1, loved. */
export interface Liked<T extends Choice = Choice> {
  book: T;
  weight: number;
}

export interface Taste<T extends Choice = Choice> {
  past: Liked<T>[];
  /** What the reader said they like, from 0 to 1. */
  genres: Map<string, number>;
  authors: Set<string>;
  themes: Set<string>;
  /** From 0, only what fits, to 3, mostly what many people read. */
  popular: number;
}

/** Why a book is suggested, the strongest reason first. */
export type Reason<T extends Choice = Choice> = { kind: 'alike' | 'series' | 'genres'; of: T } | { kind: 'author'; of: string };

export interface Suggested<T extends Choice = Choice> {
  book: T;
  worth: number;
  reasons: Reason<T>[];
  /** Genres and themes it shares with what the reader likes. */
  shared: string[];
}

// Tried on the reading histories of goodbooks-10k: see `worth.test.ts`.
const ALIKE = 2;
const AUTHOR = 2;
const SERIES = 1.5;
const GENRES = 1;
const THEMES = 0.5;
const GOOD = 0.25 * STEP;
/** What a step in readers is worth, by how much the reader wants popular books. */
const POPULAR = [0, 0.12, 0.26, 0.6];
/** How many must have rated a book to be suggested, by the same, and how good it must be then. */
const RATED_BY = [0, 20, 100, 1000];
const GOOD_ENOUGH = 3.9;
/** So few are no choice. */
const NO_CHOICE = 3;
/** As much as two loved books. */
const NAMED = 2;
/** Nearly every novel is that, so it says little. */
const RARE = 0.02;

/** So that ten books by one author don't count ten times. */
const eased = (sum: number) => sum / (1 + Math.abs(sum));

/** What the reader's past says, added up. */
export class Leaning<T extends Choice = Choice> {
  readonly genres = new Map<string, number>();
  private readonly authors = new Map<string, number>();
  private readonly series = new Map<string, Told<T>>();
  private readonly near = new Map<number, Told<T>>();
  private readonly loved: Liked<T>[];

  /** [usual] is how common each genre is among all books, from 0 to 1. */
  constructor(
    private readonly taste: Taste<T>,
    private readonly usual: ReadonlyMap<string, number>,
  ) {
    const all = taste.past.reduce((sum, { weight }) => sum + Math.abs(weight), 0) || 1;
    for (const liked of taste.past) {
      const { book, weight } = liked;
      for (const genre of book.genres) add(this.genres, genre, weight / all);
      if (book.author) add(this.authors, book.author, weight);
      if (book.series) tell(this.series, book.series, weight, liked);
      book.alike.forEach((id, place) => tell(this.near, id, weight * (1 - Math.min(place, 20) / 24), liked));
    }
    for (const [genre, much] of taste.genres) add(this.genres, genre, much);
    for (const author of taste.authors) add(this.authors, author, NAMED);
    this.loved = taste.past.filter(({ weight }) => weight > 0).sort((a, b) => b.weight - a.weight);
  }

  /** Those the reader likes more than most people do, the clearest first. */
  favourites(): string[] {
    return [...this.genres.keys()].filter((genre) => this.lean(genre) > 0).sort((a, b) => this.lean(b) - this.lean(a));
  }

  judge(book: T): Suggested<T> {
    const reasons: { by: number; why: Reason<T> }[] = [];
    // A site may name the one as like the other, and not the other way round.
    const near = this.near.get(book.id) ?? this.backwards(book);
    const alike = near ? ALIKE * eased(near.sum) : 0;
    if (near && alike > 0) reasons.push({ by: alike, why: { kind: 'alike', of: near.of.book } });
    const begun = book.series ? this.series.get(book.series) : undefined;
    const series = begun ? SERIES * eased(begun.sum) : 0;
    if (begun && series > 0) reasons.push({ by: series, why: { kind: 'series', of: begun.of.book } });
    const author = AUTHOR * eased(this.authors.get(book.author) ?? 0);
    if (author > 0) reasons.push({ by: author, why: { kind: 'author', of: book.author } });
    const genres = (GENRES * book.genres.reduce((sum, genre) => sum + this.lean(genre), 0)) / Math.sqrt(book.genres.length || 1);
    const shared = book.genres.filter((genre) => this.lean(genre) > 0).sort((a, b) => this.lean(b) - this.lean(a));
    const like = genres > 0 ? mostShared(this.loved, shared) : undefined;
    if (like) reasons.push({ by: genres, why: { kind: 'genres', of: like } });
    const themes = book.themes.filter((theme) => this.taste.themes.has(theme));
    const readers = (POPULAR[this.taste.popular] ?? 0) * book.readers;
    return {
      book,
      worth: alike + series + author + genres + THEMES * eased(themes.length) + GOOD * book.safe + readers,
      reasons: reasons.sort((a, b) => b.by - a.by).map(({ why }) => why),
      shared: [...themes, ...shared],
    };
  }

  private lean(genre: string): number {
    return (this.genres.get(genre) ?? 0) / Math.sqrt(Math.max(this.usual.get(genre) ?? 0, RARE));
  }

  private backwards(book: T): Told<T> | undefined {
    const [of] = book.alike.length > 0 ? this.loved.filter((liked) => book.alike.includes(liked.book.id)) : [];
    return of && { sum: of.weight / 2, of };
  }
}

/** The best first. */
export function suggest<T extends Choice>(taste: Taste<T>, choices: readonly T[], usual: ReadonlyMap<string, number>): Suggested<T>[] {
  const leaning = new Leaning(taste, usual);
  return choices.map((book) => leaning.judge(book)).sort(better);
}

export const better = (a: Suggested, b: Suggested) => b.worth - a.worth || a.book.id - b.book.id;

/**
 * Those as popular as the reader wants them. Where there are hardly any, they need not be quite as popular: a small
 * library, or one that few of its books are rated in yet, still has something to read. What goes on with a series the
 * reader is in needs no other readers.
 */
export function popularEnough<T extends Choice>(from: readonly Suggested<T>[], popular: number): readonly Suggested<T>[] {
  for (let level = popular; level > 0; level--) {
    const fits = from.filter(
      ({ book: { rated }, reasons }) =>
        reasons.some(({ kind }) => kind === 'series') || (rated && rated.ratings >= RATED_BY[level] && rated.score >= GOOD_ENOUGH),
    );
    if (fits.length >= NO_CHOICE) return fits;
  }
  return from;
}

/** Books for children are for who reads them or asks for them, however many love them. */
export function forTheirAge<T extends Choice>({ past, genres, authors }: Taste<T>, choices: readonly T[]): T[] {
  const liked = past.flatMap(({ book, weight }) => (weight > 0 ? [book] : []));
  if (genres.has(CHILDREN) || liked.filter(isForChildren).length > liked.length * SOME) return [...choices];
  const known = new Set([...authors, ...liked.map(({ author }) => author)]);
  return choices.filter((book) => !isForChildren(book) || (book.author && known.has(book.author)));
}

const CHILDREN = 'children';
/** Of those children read, grown-ups read these too. */
const FOR_ALL = ['young-adult', 'classics'];
const SOME = 0.1;
const isForChildren = ({ genres }: Choice) => genres.includes(CHILDREN) && !genres.some((genre) => FOR_ALL.includes(genre));

/** Of a series only the volume that comes next: the first one after what was read. [volumes] are all there are. */
export function onlyNext<T extends Choice>(choices: readonly T[], volumes: readonly Choice[], read: readonly Choice[]): T[] {
  const last = new Map<string, number>();
  for (const { series, number } of read) if (series && number) last.set(series, Math.max(last.get(series) ?? 0, number));
  const readIds = new Set(read.map((book) => book.id));
  const next = new Map<string, number>();
  for (const { id, series, number } of volumes) {
    // Stories between two volumes have numbers such as 1.5.
    if (!series || !number || !Number.isInteger(number) || readIds.has(id) || number <= (last.get(series) ?? 0)) continue;
    next.set(series, Math.min(next.get(series) ?? Infinity, number));
  }
  return choices.filter(({ series, number }) => !series || (next.has(series) ? next.get(series) === number : !number));
}

/** Takes from the top, but no more than [perAuthor] by one author, and one of a series. */
export function varied<T extends Choice>(ranked: readonly Suggested<T>[], most: number, perAuthor = 2): Suggested<T>[] {
  const [authors, series] = [new Map<string, number>(), new Set<string>()];
  const taken: Suggested<T>[] = [];
  for (const one of ranked) {
    if (taken.length === most) break;
    const { book } = one;
    if ((book.author && (authors.get(book.author) ?? 0) >= perAuthor) || (book.series && series.has(book.series))) continue;
    add(authors, book.author, 1);
    if (book.series) series.add(book.series);
    taken.push(one);
  }
  return taken;
}

/** What several books of the reader say together, and the one they liked most. */
interface Told<T extends Choice> {
  sum: number;
  of: Liked<T>;
}

function tell<K, T extends Choice>(to: Map<K, Told<T>>, key: K, much: number, liked: Liked<T>): void {
  const there = to.get(key);
  to.set(key, { sum: (there?.sum ?? 0) + much, of: there && there.of.weight >= liked.weight ? there.of : liked });
}

const add = <K>(to: Map<K, number>, key: K, much: number) => to.set(key, (to.get(key) ?? 0) + much);

/** The book among those loved that has the most of these genres, the most loved first. */
function mostShared<T extends Choice>(loved: readonly Liked<T>[], genres: readonly string[]): T | undefined {
  const shares = (book: T) => book.genres.filter((genre) => genres.includes(genre)).length;
  let best: T | undefined;
  for (const { book } of loved) if (shares(book) > (best ? shares(best) : 0)) best = book;
  return best;
}
