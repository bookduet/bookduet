import type { Row } from '../advice/messages';
import { genreName, VAGUE } from '../works/genres';
import { keyOf, type Work } from '../works/work';
import { worthOf } from '../score/score';
import { forTheirAge, Leaning, popularEnough, suggest, varied, type Choice, type Liked, type Reason, type Suggested, type Taste } from './mix';

/** A work that may be suggested, or that the reader knows. */
export interface Book extends Choice {
  work: Work;
  /** As the reader's own app writes it. Null for a book they don't have. */
  called: { title: string; author: string } | null;
}

/** A row before its books are looked up. */
export type Planned = Omit<Row, 'books'> & { books: Suggested<Book>[] };

export interface Shelf {
  taste: Taste<Book>;
  usual: ReadonlyMap<string, number>;
  /** What may be suggested. */
  choices: Book[];
  /** Books of the reader that wait to be read. */
  waiting: Book[];
  /** Liked before others that were liked as much: when each was read. */
  readAt: ReadonlyMap<number, number>;
  /** Whether the choices are the reader's own. Then a short row is better than none. */
  own: boolean;
  /** Of the genres' names. */
  language?: string;
}

const MOST_SHOWN = 20;
const MOST_PICKED = 10;
const LEAST_SHOWN = 3;
const MOST_BECAUSE = 3;
const MOST_GENRES = 3;
const MOST_REASONS = 2;
/** How popular a book is that many love, whatever the reader wants of the others. */
const LOVED = 2;
/** What can be read or heard in an evening. */
const SHORT = { pages: 160, minutes: 240 };

export function rowsOf(shelf: Shelf): Planned[] {
  const { taste, usual, waiting, own, language } = shelf;
  const choices = forTheirAge(taste, shelf.choices);
  const ranked = suggest(taste, choices, usual);
  const enough = (from: readonly Suggested<Book>[]) => popularEnough(from, taste.popular);
  const row = (id: string, kind: Row['kind'], from: readonly Suggested<Book>[], least = own ? 1 : LEAST_SHOWN, about?: string): Planned[] => {
    const books = varied(from, MOST_SHOWN);
    return books.length < least ? [] : [{ id, kind, about, books }];
  };
  const liked = likedGenres(taste, usual);
  const genres = liked.length > 0 ? liked.slice(0, MOST_GENRES) : usualGenres(usual);
  // Without a taste these are the best of all genres, so the row names none.
  const loved = ranked
    .filter(({ book }) => book.rated && (liked.length === 0 || sharesOf(book, genres).length > 0))
    .sort((a, b) => worthOf(b.book.rated!) - worthOf(a.book.rated!) || a.book.id - b.book.id);
  const authors = new Set(likedAuthors(taste));
  const isNew = ({ book }: Suggested<Book>) => authors.has(book.author) && (book.work.year ?? 0) >= new Date().getFullYear() - 1;
  const heard = suggest(taste, own ? choices : waiting, usual).filter(({ book }) => book.work.audio);
  return [
    ...becauseOf(shelf, ranked, enough),
    ...picks(enough(ranked)),
    ...row('short', 'Short', enough(ranked.filter(({ book }) => isShort(book.work)))),
    ...row(
      'loved',
      'LovedInGenres',
      popularEnough(loved, Math.max(taste.popular, LOVED)),
      undefined,
      liked.length > 0 ? new Intl.ListFormat(language ?? 'en').format(genres.map((genre) => named(genre, language))) : undefined,
    ),
    ...genres.flatMap((genre) =>
      row(`genre:${genre}`, 'Genre', enough(ranked.filter(({ book }) => book.genres.includes(genre))), undefined, genreName(genre, language)),
    ),
    ...row('audio', 'NowAsAudio', heard, 1),
    ...row('new', 'NewByAuthors', ranked.filter(isNew), 1),
  ];
}

/** The clearest first. */
export function likedGenres(taste: Taste<Book>, usual: ReadonlyMap<string, number>): string[] {
  return new Leaning(taste, usual).favourites().filter((genre) => genre !== VAGUE);
}

/** For a reader who said nothing. [usual] has the most usual first. */
export function usualGenres(usual: ReadonlyMap<string, number>): string[] {
  return [...usual.keys()].filter((genre) => genre !== VAGUE).slice(0, MOST_GENRES);
}

/** Those the reader named, then those of the books they liked most. */
export function likedAuthors({ authors, past }: Taste<Book>): string[] {
  const loved = past.filter(({ weight, book }) => weight > 0 && book.author).sort((a, b) => b.weight - a.weight);
  return [...new Set([...authors, ...loved.map(({ book }) => book.author)])];
}

/** Why, in a few words: titles and authors the reader likes. */
export function becauseIn({ kind, about }: Pick<Row, 'kind' | 'about'>, { book, reasons }: Suggested<Book>): string[] {
  if (kind === 'BecauseOf') return about ? [about] : [];
  const exact = reasons.filter(({ kind: why }) => why !== 'genres');
  const said = (reason: Reason<Book>) => (reason.kind === 'author' ? book.work.author : titleOf(reason.of));
  return [...new Set((exact.length > 0 ? exact : reasons).map(said))].slice(0, MOST_REASONS);
}

export function themesIn({ book, shared }: Suggested<Book>, language?: string): string[] {
  return shared
    .filter((each) => each !== VAGUE)
    .slice(0, MOST_REASONS)
    .map((each) => (book.themes.includes(each) ? each.toLowerCase() : named(each, language)));
}

/** For the last books the reader liked: what is by the same author, what readers of it liked too, and what is of its kind. */
function becauseOf(
  { taste, readAt, own }: Shelf,
  ranked: readonly Suggested<Book>[],
  enough: (from: Suggested<Book>[]) => readonly Suggested<Book>[],
): Planned[] {
  const at = ({ book }: Liked<Book>) => readAt.get(book.id) ?? 0;
  const last = taste.past.filter(({ weight }) => weight > 0).sort((a, b) => at(b) - at(a) || b.weight - a.weight);
  const [rows, taken]: [Planned[], Set<number>] = [[], new Set()];
  for (const { book } of last) {
    if (rows.length === MOST_BECAUSE) break;
    const books = varied(enough(ranked.filter((each) => !taken.has(each.book.id) && isLike(each.book, book))), MOST_SHOWN);
    if (books.length < (own ? 1 : LEAST_SHOWN)) continue;
    for (const each of books) taken.add(each.book.id);
    rows.push({ id: `because:${keyOf(book.id)}`, kind: 'BecauseOf', about: titleOf(book), books });
  }
  return rows;
}

function picks(ranked: readonly Suggested<Book>[]): Planned[] {
  const books = varied(ranked, MOST_PICKED, 1);
  return books.length > 0 ? [{ id: 'pick', kind: 'Pick', books }] : [];
}

function isLike(book: Book, liked: Book): boolean {
  if (liked.alike.includes(book.id) || book.alike.includes(liked.id)) return true;
  if ((book.author && book.author === liked.author) || (book.series && book.series === liked.series)) return true;
  return sharesOf(book, liked.genres).filter((genre) => genre !== VAGUE).length > 1;
}

const isShort = ({ pages, minutes }: Work) => (pages ? pages <= SHORT.pages : !!minutes && minutes <= SHORT.minutes);
const sharesOf = (book: Book, genres: readonly string[]) => book.genres.filter((genre) => genres.includes(genre));
const titleOf = (book: Book) => book.called?.title ?? book.work.title;
/** The app puts these into sentences of its own. */
const named = (genre: string, language?: string) => genreName(genre, language).toLowerCase();
