import type { Work } from '../works/work';
import type { Suggested, Taste } from './mix';
import { becauseIn, likedAuthors, likedGenres, rowsOf, themesIn, usualGenres, type Book, type Shelf } from './rows';

const book = (id: number, more: Partial<Book> = {}, work: Partial<Work> = {}): Book => ({
  ...{ id, author: `author ${id}`, series: null, number: null, genres: [], pages: null, alike: [], themes: [], readers: 0, safe: 0 },
  ...{ rated: { score: 4.5, ratings: 100_000 }, called: null, ...more },
  work: { id, title: `Title ${id}`, author: `Author ${id}`, pages: 400, minutes: null, audio: false, year: 1990, ...work } as Work,
});
const taste = (more: Partial<Taste<Book>> = {}): Taste<Book> => ({
  ...{ past: [], genres: new Map(), authors: new Set(), themes: new Set(), popular: 0 },
  ...more,
});
const usual = new Map([
  ['fiction', 0.9],
  ['fantasy', 0.25],
  ['crime', 0.2],
  ['history', 0.1],
  ['romance', 0.05],
]);
const shelf = (more: Partial<Shelf> = {}): Shelf => ({ taste: taste(), usual, choices: [], waiting: [], readAt: new Map(), own: false, ...more });
const shown = (from: Shelf) => Object.fromEntries(rowsOf(from).map((row) => [row.id, row.books.map((each) => each.book.id)]));
const many = (from: number, much: number, more: Partial<Book> = {}, work: Partial<Work> = {}) =>
  Array.from({ length: much }, (_, n) => book(from + n, more, work));

describe('The rows of the page of suggestions', () => {
  it('has none without books', () => {
    expect(rowsOf(shelf())).toEqual([]);
  });

  it('shows who said nothing the best of the usual genres, and names no genre they like', () => {
    const rows = rowsOf(shelf({ choices: many(1, 4, { genres: ['fiction', 'fantasy'] }) }));
    expect(rows.map(({ id }) => id)).toEqual(['pick', 'loved', 'genre:fantasy']);
    expect(rows[1].about).toBeUndefined();
  });

  it('has a row for what is like each of the last books that were liked, and no book in two of them', () => {
    const past = [1, 2].map((id) => ({ book: book(id, { author: 'Ann', called: { title: `My ${id}`, author: 'Ann' } }), weight: 1 }));
    const [first, second] = [many(10, 3, { alike: [1, 2] }), many(20, 3, { alike: [1] })];
    const from = shelf({
      taste: taste({ past }),
      choices: [...first, ...second],
      readAt: new Map([
        [2, 200],
        [1, 100],
      ]),
    });
    const because = rowsOf(from).filter(({ kind }) => kind === 'BecauseOf');
    expect(because.map(({ id, about, books }) => [id, about, books.map((each) => each.book.id).sort()])).toEqual([
      ['because:w2', 'My 2', [10, 11, 12]],
      ['because:w1', 'My 1', [20, 21, 22]],
    ]);
  });

  it('finds a book like another by its author, its series, or two genres that say something', () => {
    const past = [{ book: book(1, { author: 'Ann', series: 'Amber', genres: ['fiction', 'fantasy', 'crime'] }), weight: 1 }];
    const alike = [book(2, { author: 'Ann' }), book(3, { series: 'Amber' }), book(4, { genres: ['fantasy', 'crime'] })];
    const from = shelf({ taste: taste({ past }), choices: [...alike, book(5, { genres: ['fiction', 'fantasy'] })] });
    expect(shown(from)['because:w1'].sort()).toEqual([2, 3, 4]);
  });

  it('leaves out a row with next to nothing, unless the books are the reader’s own', () => {
    const choices = many(1, 2, {}, { pages: 100 });
    expect(shown(shelf({ choices }))).not.toHaveProperty('short');
    expect(shown(shelf({ choices, own: true })).short).toHaveLength(2);
  });

  it('knows a short book by its pages, or else by how long it is read', () => {
    const choices = [
      book(1, {}, { pages: 160, minutes: 900 }),
      book(2, {}, { pages: 161, minutes: 10 }),
      book(3, {}, { pages: null, minutes: 240 }),
      book(4, {}, { pages: null }),
    ];
    expect(shown(shelf({ choices, own: true })).short.sort()).toEqual([1, 3]);
  });

  it('shows recordings of what waits to be read, and new books by authors the reader likes', () => {
    const year = new Date().getFullYear();
    const choices = [book(1, { author: 'Ann' }, { year }), book(2, { author: 'Ann' }, { year: year - 2 }), book(3, {}, { year })];
    const from = shelf({ taste: taste({ authors: new Set(['Ann']) }), choices, waiting: [book(8, {}, { audio: true }), book(9)] });
    expect(shown(from)).toMatchObject({ audio: [8], new: [1] });
  });

  it('has the best books of the genres the reader likes, and names those', () => {
    const choices = [
      ...many(1, 3, { genres: ['fantasy'], rated: { score: 4.8, ratings: 100_000 } }),
      ...many(11, 1, { genres: ['crime'], rated: { score: 4.1, ratings: 100_000 } }),
      ...many(21, 3, { genres: ['history'], rated: { score: 4.9, ratings: 100_000 } }),
    ];
    const genres = new Map([
      ['crime', 1],
      ['fantasy', 0.9],
    ]);
    const loved = rowsOf(shelf({ taste: taste({ genres }), choices })).find(({ id }) => id === 'loved')!;
    expect(loved.books.map((each) => each.book.id)).toEqual([1, 2, 3, 11]);
    expect(loved.about).toBe('crime and fantasy');
  });
});

describe('What the reader likes', () => {
  it('is never just fiction', () => {
    const genres = new Map([
      ['fiction', 1],
      ['crime', 0.5],
    ]);
    expect(likedGenres(taste({ genres }), usual)).toEqual(['crime']);
    expect(usualGenres(usual)).toEqual(['fantasy', 'crime', 'history']);
  });

  it('has the authors they named before those of the books they loved most', () => {
    const past = [
      { book: book(1, { author: 'Bob' }), weight: 0.5 },
      { book: book(2, { author: 'Cid' }), weight: 1 },
      { book: book(3, { author: 'Dan' }), weight: -1 },
      { book: book(4, { author: '' }), weight: 1 },
    ];
    expect(likedAuthors(taste({ past, authors: new Set(['Ann', 'Bob']) }))).toEqual(['Ann', 'Bob', 'Cid']);
  });
});

describe('Why a book is suggested', () => {
  const liked = book(1, { called: { title: 'Моя книга', author: 'Анна' } });
  const suggested = (more: Partial<Suggested<Book>>): Suggested<Book> => ({ book: book(5), worth: 1, reasons: [], shared: [], ...more });

  it('is the book of the row, or what is surest, twice at most', () => {
    const reasons = [
      { kind: 'genres', of: book(2) },
      { kind: 'alike', of: liked },
      { kind: 'author', of: 'ann' },
      { kind: 'series', of: book(3) },
    ];
    const one = suggested({ reasons: reasons as Suggested<Book>['reasons'] });
    expect(becauseIn({ kind: 'BecauseOf', about: 'Emma' }, one)).toEqual(['Emma']);
    expect(becauseIn({ kind: 'BecauseOf' }, one)).toEqual([]);
    expect(becauseIn({ kind: 'Pick' }, one)).toEqual(['Моя книга', 'Author 5']);
    expect(becauseIn({ kind: 'Pick' }, suggested({ reasons: [{ kind: 'genres', of: book(2) }] }))).toEqual(['Title 2']);
  });

  it('names themes and genres in small letters, but not fiction', () => {
    expect(themesIn(suggested({ book: book(5, { themes: ['Dragons'] }), shared: ['fiction', 'Dragons', 'fantasy', 'crime'] }))).toEqual([
      'dragons',
      'fantasy',
    ]);
  });
});
