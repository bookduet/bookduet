import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

import { scoreOf, stepsOf } from '../../src/bookduet/score/score';
import type { Choice } from '../../src/bookduet/taste/mix';
import { genresOf } from '../../src/bookduet/works/genres';
import { titleKey } from '../../src/bookduet/works/names';

// Whether a way to suggest is worth having: hide the last fifth of what each reader read, and count how much of it the
// first ten suggestions made from the rest find again.

export interface Read {
  book: Choice;
  stars: number;
}

export interface Shelves {
  books: Choice[];
  /** What each reader read, the oldest first. */
  readers: Read[][];
}

/** The books to suggest to someone with this past, the best first. */
export type Way = (past: readonly Read[], unread: readonly Choice[]) => readonly Choice[];

/** How many of the hidden books the first [most] suggestions find, for the average reader. */
export function worth({ books, readers }: Shelves, way: Way, most = 10): number {
  let found = 0;
  for (const all of readers) {
    const past = all.slice(0, Math.ceil(all.length * 0.8));
    const [seen, hidden] = [new Set(past.map(({ book }) => book.id)), new Set(all.slice(past.length).map(({ book }) => book.id))];
    const unread = books.filter((book) => !seen.has(book.id));
    found += way(past, unread)
      .slice(0, most)
      .filter((book) => hidden.has(book.id)).length;
  }
  return found / readers.length;
}

/** What to beat: the most read books of the three genres the reader reads most. */
export const popularInGenres: Way = (past, unread) => {
  const often = new Map<string, number>();
  for (const { book } of past) for (const genre of book.genres) often.set(genre, (often.get(genre) ?? 0) + 1);
  const top = [...often.keys()].sort((a, b) => often.get(b)! - often.get(a)!).slice(0, 3);
  return unread.filter((book) => book.genres.some((genre) => top.includes(genre))).sort((a, b) => b.readers - a.readers);
};

export function usualGenres(books: readonly Choice[]): Map<string, number> {
  const usual = new Map<string, number>();
  for (const { genres } of books) for (const genre of genres) usual.set(genre, (usual.get(genre) ?? 0) + 1 / books.length);
  return usual;
}

/** The same numbers at every run. */
function dice(seed: number): () => number {
  let state = seed;
  return () => {
    state = (state * 1664525 + 1013904223) % 4294967296;
    return state / 4294967296;
  };
}

/**
 * Made-up readers. Nobody of them follows our sums: each picks the next book by chance, half the time what everyone reads,
 * else something by an author or in a genre of theirs, and goes on with a series now and then.
 */
export function madeUp(): Shelves {
  const next = dice(7);
  const pick = <T>(from: readonly T[]) => from[Math.floor(next() * from.length)];
  const genres = ['fantasy', 'crime', 'history', 'romance', 'science-fiction', 'classics', 'humour', 'biography'];
  const books = Array.from({ length: 1500 }, (_, id): Choice => {
    const author = id % 250;
    return {
      ...{ id, author: `author ${author}`, genres: [...new Set([genres[author % 8], pick(genres)])], pages: null, themes: [], alike: [] },
      ...(author % 3 === 0 ? { series: `series ${author}`, number: 1 + Math.floor(id / 250) } : { series: null, number: null }),
      ...{ readers: next() + next() + next() + next() - 2, safe: next() - 1, rated: null },
    };
  });
  const crowd = books.flatMap((book) => Array<Choice>(Math.ceil(4 * Math.exp(1.5 * book.readers))).fill(book));
  const ofAuthor = (author: string) => pick(books.filter((book) => book.author === author));
  const readers = Array.from({ length: 300 }, () => {
    const mine = [pick(genres), pick(genres)];
    const read: Read[] = [];
    while (read.length < 25) {
      const [last, how] = [read.at(-1)?.book, next()];
      let book = pick(crowd);
      if (how < 0.2 && last?.series) book = books.find((each) => each.series === last.series && each.number === last.number! + 1) ?? book;
      else if (how < 0.35 && read.length > 0) book = ofAuthor(pick(read).book.author);
      else if (how < 0.7) for (let time = 0; time < 20 && !book.genres.some((genre) => mine.includes(genre)); time++) book = pick(crowd);
      if (!read.some((each) => each.book === book)) read.push({ book, stars: book.genres.some((genre) => mine.includes(genre)) ? 5 : 3 });
    }
    return read;
  });
  return { books, readers };
}

function table(text: string): string[][] {
  return text
    .split('\n')
    .slice(1)
    .filter(Boolean)
    .map((line) => [...line.matchAll(/(?:^|,)(?:"((?:[^"]|"")*)"|([^,]*))/g)].map((field) => field[1] ?? field[2]));
}

/**
 * Real readers, when somebody has them: https://github.com/zygmuntz/goodbooks-10k, six million ratings in the order they
 * were given. It isn't ours to pass on, so its folder is named in GOODBOOKS and nothing of it is kept here.
 */
export function goodbooks(folder: string, oneIn = 200): Shelves | null {
  if (!existsSync(join(folder, 'ratings.csv'))) return null;
  const read = (name: string) => table(readFileSync(join(folder, `${name}.csv`), 'utf8'));
  const tags = new Map(read('tags').map(([id, name]) => [id, genresOf([name.replaceAll('-', ' ')]).at(0)]));
  const tagged = new Map<string, Map<string, number>>();
  for (const [book, tag, count] of read('book_tags')) {
    const genre = tags.get(tag);
    if (!genre) continue;
    const counts = tagged.get(book) ?? new Map<string, number>();
    tagged.set(book, counts.set(genre, (counts.get(genre) ?? 0) + Number(count)));
  }
  const rows = read('books');
  const logs = rows.map((row) => Math.log(Number(row[13])));
  const usual = logs.reduce((sum, each) => sum + each, 0) / logs.length;
  const apart = Math.sqrt(logs.reduce((sum, each) => sum + (each - usual) ** 2, 0) / logs.length);
  const books = rows.map((row): Choice => {
    const [, series, number] = /\(([^()]+?),? #([\d.]+)\)$/.exec(row[10]) ?? [];
    const genres = [...(tagged.get(row[1]) ?? [])].sort((a, b) => b[1] - a[1]);
    const ratings = Number(row[13]);
    const score = scoreOf([{ source: 'goodreads', value: Number(row[12]), outOf: 5, ratings }])!;
    return {
      ...{ id: Number(row[0]), author: row[7].split(',')[0], series: series ? titleKey(series) : null, number: Number(number) || null },
      genres: genres
        .filter(([, count]) => count > genres[0][1] / 20)
        .slice(0, 5)
        .map(([genre]) => genre),
      ...{ pages: null, alike: [], themes: [], readers: stepsOf({ readers: ratings, usual, apart }) },
      ...{ safe: score.safe, rated: score },
    };
  });
  const byId = new Map(books.map((book) => [book.id, book]));
  const readers = new Map<number, Read[]>();
  for (const line of readFileSync(join(folder, 'ratings.csv'), 'utf8').split('\n').slice(1)) {
    const [reader, book, stars] = line.split(',').map(Number);
    if (reader % oneIn !== 1 || !byId.has(book)) continue;
    readers.set(reader, [...(readers.get(reader) ?? []), { book: byId.get(book)!, stars }]);
  }
  return { books, readers: [...readers.values()].filter((all) => all.length >= 20) };
}
