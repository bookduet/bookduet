import { HistoryProblem, type FoundPast } from './found';

/**
 * How much a file may hold. A file comes from anywhere: a small one can unpack to more than the server has room for.
 * Real ones are far below: Amazon's file of thirteen years of reading has 60,000 sessions and 40 MB.
 */
export const LIMITS = {
  bytes: 2 ** 31,
  files: 100_000,
  rows: 1_000_000,
  books: 50_000,
  columns: 500,
  /** What is kept of a cell, a title or a name. */
  letters: 500,
  /** A review may be long; a cell without its closing quote goes on to the end of the table. */
  cell: 100_000,
  /** A zip in a zip in a zip has nothing for us. */
  depth: 2,
};

/** The book `key` stands for, a new one when it wasn't there. A book too many stops the reading. */
export function bookOf<T>(books: Map<string, T>, key: string, make: () => T): T {
  const there = books.get(key);
  if (there !== undefined) return there;
  if (books.size >= LIMITS.books) throw new HistoryProblem('too-large');
  const made = make();
  books.set(key, made);
  return made;
}

/** Keeps the books with a title. A book too many stops the reading. */
export function keepBook(books: FoundPast[], book: FoundPast): void {
  if (!book.title) return;
  if (books.length >= LIMITS.books) throw new HistoryProblem('too-large');
  books.push(book);
}
