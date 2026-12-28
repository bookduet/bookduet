import { forTheirAge, onlyNext, popularEnough, suggest, varied, type Choice, type Taste } from './mix';

const book = (id: number, more: Partial<Choice> = {}): Choice => ({
  ...{ id, author: `author ${id}`, series: null, number: null, genres: [], pages: null, alike: [], themes: [] },
  ...{ readers: 0, safe: 0, rated: null, ...more },
});
const taste = (more: Partial<Taste> = {}): Taste => ({ past: [], genres: new Map(), authors: new Set(), themes: new Set(), popular: 2, ...more });
const usual = new Map([
  ['fantasy', 0.25],
  ['crime', 0.04],
]);
const worthOf = (asked: Taste, choice: Choice) => suggest(asked, [choice], usual)[0].worth;

// Every number here is worked out by hand from the weights in `mix.ts`.
describe('What a book is worth to a reader', () => {
  const loved = book(1, { author: 'Ann', series: 'Amber', number: 1, genres: ['fantasy'], alike: [7, 8] });
  const past = taste({ past: [{ book: loved, weight: 1 }] });

  it.each<[string, Partial<Choice>, number]>([
    ['nothing in common', {}, 0],
    // 2 for authors, times 1 / (1 + 1) for one loved book.
    ['the same author', { author: 'Ann' }, 1],
    ['the same series', { series: 'Amber', number: 2 }, 0.75],
    // All of the past is fantasy, of which there is a quarter among all books: 1 / sqrt(0.25).
    ['the same genre', { genres: ['fantasy'] }, 2],
    ['the same genre, and one the reader never read', { genres: ['fantasy', 'crime'] }, 2 / Math.sqrt(2)],
    ['good by 2 steps of 0.3, a quarter of which counts', { safe: 2 }, 0.15],
    ['read by one step more than usual', { readers: 1 }, 0.26],
  ])('%s', (_, more, worth) => {
    expect(worthOf(past, book(5, more))).toBeCloseTo(worth, 10);
  });

  it('goes by what readers of a site liked too, the nearest first', () => {
    expect(worthOf(past, book(7))).toBeCloseTo(1, 10);
    // The second place counts 23 of 24: 2 * (23/24) / (1 + 23/24).
    expect(worthOf(past, book(8))).toBeCloseTo(46 / 47, 10);
    // Said of the new book and not of the old one, it counts half: 2 * 0.5 / 1.5.
    expect(worthOf(past, book(9, { alike: [1] }))).toBeCloseTo(2 / 3, 10);
  });

  it('counts against a book what the reader hated', () => {
    const hated = taste({ past: [{ book: loved, weight: -1 }] });
    expect(worthOf(hated, book(5, { author: 'Ann' }))).toBeCloseTo(-1, 10);
    expect(worthOf(hated, book(5, { genres: ['fantasy'] }))).toBeCloseTo(-2, 10);
    expect(suggest(hated, [book(5, { author: 'Ann', genres: ['fantasy'] })], usual)[0].reasons).toEqual([]);
  });

  it('takes the reader at their word when there is no past', () => {
    const said = taste({ genres: new Map([['crime', 0.5]]), authors: new Set(['Ann']), themes: new Set(['dragons']) });
    expect(worthOf(said, book(5, { genres: ['crime'] }))).toBeCloseTo(0.5 / 0.2, 10);
    // As much as two loved books: 2 * 2 / 3.
    expect(worthOf(said, book(5, { author: 'Ann' }))).toBeCloseTo(4 / 3, 10);
    expect(worthOf(said, book(5, { themes: ['dragons'] }))).toBeCloseTo(0.25, 10);
  });

  it('minds how many read it as much as the reader wants', () => {
    const known = book(5, { readers: 1 });
    expect([0, 1, 2, 3].map((popular) => worthOf(taste({ popular }), known))).toEqual([0, 0.12, 0.26, 0.6]);
  });

  it('gives the reasons, the strongest first', () => {
    const [one] = suggest(past, [book(7, { author: 'Ann', series: 'Amber', number: 2, genres: ['fantasy'] })], usual);
    expect(one.reasons).toEqual([
      { kind: 'genres', of: loved },
      { kind: 'alike', of: loved },
      { kind: 'author', of: 'Ann' },
      { kind: 'series', of: loved },
    ]);
    expect(one.shared).toEqual(['fantasy']);
  });

  it('knows no reason without a taste, and puts the good and much read first', () => {
    const ranked = suggest(taste(), [book(1), book(2, { readers: 2 }), book(3, { safe: 1 })], usual);
    expect(ranked.map((each) => each.book.id)).toEqual([2, 3, 1]);
    expect(ranked.flatMap((each) => each.reasons)).toEqual([]);
  });
});

describe('Of a series', () => {
  const volumes = [1, 2, 3, 4].map((number) => book(number, { series: 'Amber', number }));

  it('only the first volume is suggested to who read none', () => {
    expect(onlyNext(volumes, volumes, [])).toEqual([volumes[0]]);
  });

  it('only the one after the last that was read', () => {
    expect(onlyNext([volumes[0], volumes[2], volumes[3]], volumes, [volumes[1]])).toEqual([volumes[2]]);
  });

  it('none when the next one may not be suggested, and none when all were read', () => {
    expect(onlyNext(volumes.slice(1), volumes, [])).toEqual([]);
    expect(onlyNext(volumes, volumes, volumes)).toEqual([]);
  });

  it('a story between two volumes is not the next one', () => {
    const between = book(9, { series: 'Amber', number: 1.5 });
    expect(onlyNext([between, volumes[1]], [...volumes, between], [volumes[0]])).toEqual([volumes[1]]);
  });
});

describe('As popular as the reader wants', () => {
  const rated = (id: number, score: number, ratings: number, more: Partial<Choice> = {}) => book(id, { rated: { score, ratings }, ...more });
  const enough = (popular: number, from: Choice[], past: Taste['past'] = []) =>
    popularEnough(suggest(taste({ past, popular }), from, usual), popular)
      .map((each) => each.book.id)
      .sort((a, b) => a - b);
  const three = (from: number, score: number, ratings: number) => [0, 1, 2].map((more) => rated(from + more, score, ratings));

  it.each([
    [3, [1, 2, 3]],
    [2, [1, 2, 3, 4, 5, 6]],
    [1, [1, 2, 3, 4, 5, 6, 7, 8, 9]],
    [0, [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]],
  ])('level %i wants so many ratings', (popular, ids) => {
    const from = [...three(1, 4.2, 1000), ...three(4, 4.2, 100), ...three(7, 4.2, 20), rated(10, 4.9, 19), book(11)];
    expect(enough(popular, from)).toEqual(ids);
  });

  it('a book that few like is not made good by how many rated it', () => {
    expect(enough(3, [...three(1, 4.2, 1000), rated(4, 3.8, 9000)])).toEqual([1, 2, 3]);
  });

  it('takes less popular ones where there is no choice, and any at last', () => {
    expect(enough(3, [rated(1, 4.2, 5000), ...three(4, 4.2, 120), rated(8, 3.8, 178)])).toEqual([1, 4, 5, 6]);
    expect(enough(3, [rated(1, 4.2, 5000), book(2)])).toEqual([1, 2]);
  });

  it('goes on with a series whoever else reads it', () => {
    const begun = [{ book: book(20, { author: 'Ann', series: 'Amber', number: 1 }), weight: 1 }];
    const next = book(21, { author: 'Ann', series: 'Amber', number: 2 });
    expect(enough(3, [...three(1, 4.2, 1000), next, book(22, { author: 'Ann' })], begun)).toEqual([1, 2, 3, 21]);
  });
});

describe('Books for children', () => {
  const alice = book(1, { author: 'Carroll', genres: ['fantasy', 'children'] });
  const hobbit = book(2, { genres: ['fantasy', 'children', 'classics'] });
  const crime = book(3, { genres: ['crime'] });
  const suits = (more: Partial<Taste>) => forTheirAge(taste(more), [alice, hobbit, crime]).map(({ id }) => id);
  const liked = (count: number, more: Partial<Choice>) => Array.from({ length: count }, (_, at) => ({ book: book(100 + at, more), weight: 1 }));

  it('are for who reads them, but those that all read are for all', () => {
    expect(suits({})).toEqual([2, 3]);
    expect(suits({ past: liked(20, { genres: ['crime'] }) })).toEqual([2, 3]);
    expect(suits({ genres: new Map([['children', 0.5]]) })).toEqual([1, 2, 3]);
    expect(suits({ past: [...liked(8, { genres: ['crime'] }), ...liked(1, { genres: ['children'] })] })).toEqual([1, 2, 3]);
  });

  it('are shown of an author the reader likes', () => {
    expect(suits({ authors: new Set(['Carroll']) })).toEqual([1, 2, 3]);
    expect(suits({ past: [...liked(20, { genres: ['crime'] }), { book: book(9, { author: 'Carroll' }), weight: 0.4 }] })).toEqual([1, 2, 3]);
  });
});

describe('Some variety', () => {
  it('lets two by one author through, and one of a series', () => {
    const same = [1, 2, 3].map((id) => book(id, { author: 'Ann' }));
    const series = [4, 5].map((id) => book(id, { series: 'Amber' }));
    const nobody = [6, 7, 8].map((id) => book(id, { author: '' }));
    const ranked = [...same, ...series, ...nobody].map((each) => ({ book: each, worth: 0, reasons: [], shared: [] }));
    expect(varied(ranked, 10).map((each) => each.book.id)).toEqual([1, 2, 4, 6, 7, 8]);
    expect(varied(ranked, 3, 1).map((each) => each.book.id)).toEqual([1, 4, 6]);
  });
});
