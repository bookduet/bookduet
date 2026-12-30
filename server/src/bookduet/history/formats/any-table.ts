import type { Readable } from 'stream';

import { dayFirstIn, dayOf, isbnOf, starsOf, titleAndSeries } from '../files/cells';
import { found, type FoundPast } from '../files/found';
import { keepBook } from '../files/limits';
import { readTable, type Row } from '../files/table';

// Any table with a book in each row. The columns are guessed, and the reader has the last word.

const TITLES = ['title', 'book title', 'название', 'книга', 'name', 'book', 'titel', 'titre', 'título', 'наименование'];
const AUTHORS = ['author', 'writer', 'автор', 'authors', 'autor', 'auteur', 'by', 'авторы'];
const STARS = ['my rating', 'rating', 'stars', 'моя оценка', 'оценка', 'score', 'mark', 'grade', 'note'];
const FINISHED = [...['date read', 'finished', 'read on', 'date finished', 'дата прочтения', 'прочитано', 'end date', 'date', 'дата', 'read']];
const ISBNS = ['isbn13', 'isbn-13', 'isbn', 'isbn/uid'];
const SCALES = [5, 10, 100];

/** Which column is what, by their numbers from 0. */
export interface TableColumns {
  title: number;
  author: number | null;
  stars: number | null;
  /** The most stars there are. */
  outOf: number;
  finished: number | null;
  /** Whether 3/5/2025 is the third of May. */
  dayFirst: boolean;
  isbn: number | null;
}

export interface TableLook {
  columns: string[];
  rows: number;
  /** The first row, to show what is in each column. */
  first: string[];
  guess: TableColumns;
  /** For each column of numbers what they may be out of. */
  scales: Record<number, number[]>;
  /** The columns with days that can be read in two orders. */
  eitherOrder: number[];
}

/** 4, 4.5 and 4,5, and also 4/5. */
const NUMBER = /^(\d{1,3}(?:[.,]\d+)?)(?:\s*\/\s*\d{1,3})?$/;
/** Only 3/5/2025 can be read in two orders: with dots the day is always first, with dashes the year. */
const TWO_ORDERS = /^\d{1,2}\/\d{1,2}\/\d{2,4}/;

/** What one column has in all of its rows. */
class Seen {
  days = 0;
  dayFirst: boolean | null = null;
  private hasSlashes = false;
  private hasOthers = false;
  private best: number | null = null;

  saw(cell: string): void {
    if (!cell) return;
    const number = NUMBER.exec(cell)?.[1].replace(',', '.');
    if (number === undefined) this.hasOthers = true;
    else this.best = Math.max(this.best ?? 0, Number(number));
    if (dayOf(cell) === null) return;
    this.days++;
    this.dayFirst ??= dayFirstIn(cell);
    this.hasSlashes ||= TWO_ORDERS.test(cell);
  }

  get isNumbers(): boolean {
    return !this.hasOthers && this.best !== null && this.best <= SCALES[SCALES.length - 1];
  }

  get isEitherOrder(): boolean {
    return this.days > 0 && this.dayFirst === null && this.hasSlashes;
  }

  get scales(): number[] {
    return SCALES.filter((scale) => scale >= (this.best ?? 0));
  }
}

/** Null when it isn't a table with a row in it. */
export async function lookAt(content: Readable): Promise<TableLook | null> {
  let names: string[] = [];
  let seen: Seen[] = [];
  let first: string[] | null = null;
  let rows = 0;
  await readTable(content, (columns) => {
    names = [...columns.names];
    seen = names.map(() => new Seen());
    return (row) => {
      const cells = names.map((_, at) => row.at(at));
      rows++;
      first ??= cells;
      cells.forEach((cell, at) => seen[at].saw(cell));
    };
  });
  if (!first) return null;
  const numbers = seen.flatMap((column, at) => (column.isNumbers ? [[at, column.scales] as const] : []));
  return {
    ...{ columns: names, rows, first, guess: guess(names, seen), scales: Object.fromEntries(numbers) },
    eitherOrder: seen.flatMap((column, at) => (column.isEitherOrder ? at : [])),
  };
}

function guess(columns: readonly string[], seen: readonly Seen[]): TableColumns {
  const names = columns.map((name) => name.toLowerCase());
  const named = (known: readonly string[], fits: (column: Seen) => boolean = () => true): number | null => {
    const like = names.flatMap((name, at) => (known.some((each) => name.startsWith(`${each} `)) ? at : []));
    return [...known.map((each) => names.indexOf(each)), ...like].find((at) => at >= 0 && fits(seen[at])) ?? null;
  };
  const stars = named(STARS, (column) => column.isNumbers);
  const finished = named(FINISHED, (column) => column.days > 0);
  const words = seen.findIndex((column) => !column.isNumbers && column.days === 0);
  return {
    title: named(TITLES) ?? Math.max(words, 0),
    author: named(AUTHORS),
    stars,
    outOf: stars === null ? SCALES[0] : seen[stars].scales[0],
    finished,
    dayFirst: (finished === null ? null : seen[finished].dayFirst) ?? true,
    isbn: named(ISBNS),
  };
}

export async function readAs(content: Readable, columns: TableColumns): Promise<FoundPast[]> {
  const books: FoundPast[] = [];
  await readTable(content, () => (row) => keepBook(books, bookIn(row, columns)));
  return books;
}

function bookIn(row: Row, { title, author, isbn, finished, dayFirst, stars, outOf }: TableColumns): FoundPast {
  return found({
    ...titleAndSeries(row.at(title)),
    author: row.at(author),
    isbn: isbnOf(row.at(isbn)),
    finishedOn: dayOf(row.at(finished), dayFirst),
    // Who writes a list of books by hand writes down what they read.
    finished: true,
    stars: starsOf(row.at(stars), outOf),
  });
}
