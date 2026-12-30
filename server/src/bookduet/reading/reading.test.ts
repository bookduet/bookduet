import { Zone, type Sitting } from './days';
import { finishedIn, readingOf, signalsOf, spanOf, statsOf, weekOf, type Book, type Finish, type Told } from './reading';

const HOUR = 3_600_000;
const NOW = Date.parse('2026-12-18T12:00:00Z');
const BOOKS: Record<string, Book> = {
  w1: { title: 'Dune', author: 'Frank Herbert', genre: 'science-fiction', key: 'w1', bookId: 7, stars: 5 },
  w2: { title: 'Emma', author: 'Jane Austen', genre: 'classics', key: 'w2' },
  w3: { title: 'Persuasion', author: 'Jane Austen', genre: 'classics', key: 'w3' },
  pno: { title: 'Nobody Knows', author: '' },
};
const finish = (book: string, on: string | null, more: Partial<Finish> = {}): Finish => ({
  book,
  source: 'here',
  on,
  ticked: false,
  stars: null,
  ...more,
});
const past = (book: string, on: string | null, more: Partial<Finish> = {}) => finish(book, on, { source: 'kindle', past: 1, ...more });
const sitting = (book: string, from: string, hours: number, more: Partial<Sitting> = {}): Sitting => {
  const startedAt = Date.parse(from);
  return { book, source: 'here', startedAt, endedAt: startedAt + hours * HOUR, millis: hours * HOUR, heard: false, ...more };
};
type Some = { own?: Finish[]; past?: Finish[]; sat?: Sitting[]; pastSat?: Sitting[] };
const reading = (some: Some) => {
  const told: Told = {
    books: new Map(Object.entries(BOOKS)),
    own: { finishes: some.own ?? [], sittings: some.sat ?? [] },
    past: { finishes: some.past ?? [], sittings: some.pastSat ?? [] },
  };
  return readingOf(told, new Zone('UTC'), NOW);
};
const told = (some: Some) => reading(some).finishes.map(({ source, on }) => [source, on]);

describe('A book that several sources tell of', () => {
  it('was finished here, when it was read here', () => {
    expect(told({ own: [finish('w1', '2026-12-10')], past: [past('w1', '2019-05-03')] })).toEqual([['here', '2026-12-10']]);
    const read = {
      own: [finish('w1', '2026-12-10', { ticked: true })],
      past: [past('w1', '2019-05-03')],
      sat: [sitting('w1', '2026-12-09T10:00:00Z', 1)],
    };
    expect(told(read)).toEqual([['here', '2026-12-10']]);
  });

  it('was finished when a history says so, when it was only ticked here', () => {
    const ticked = finish('w1', '2026-12-10', { ticked: true });
    expect(told({ own: [ticked], past: [past('w1', '2019-05-03')] })).toEqual([['kindle', '2019-05-03']]);
    // It knows no day either.
    expect(told({ own: [ticked], past: [past('w1', null)] })).toEqual([['here', '2026-12-10']]);
    expect(told({ own: [finish('w1', null, { ticked: true })], past: [past('w1', null)] })).toEqual([['kindle', null]]);
  });

  it('is there once, but as often as it was read here', () => {
    expect(told({ past: [past('w1', null), past('w1', '2020-01-01', { source: 'goodreads' })] })).toEqual([['goodreads', '2020-01-01']]);
    const twice = [finish('w1', '2025-01-01'), finish('w1', '2026-12-10'), finish('w1', '2026-12-10', { source: 'phone' })];
    expect(told({ own: twice })).toEqual([
      ...[
        ['here', '2025-01-01'],
        ['here', '2026-12-10'],
      ],
    ]);
  });

  it('has the stars that anyone tells of, and first those of the library', () => {
    const { books } = finishedIn(
      reading({
        own: [finish('w1', '2026-12-10'), finish('w2', '2026-12-09')],
        past: [past('w1', null, { stars: 2 }), past('w2', null, { stars: 4 })],
      }),
      {},
    );
    expect(books.map(({ stars }) => stars)).toEqual([5, 4]);
  });
});

describe('Time that several sources tell of', () => {
  it('counts once', () => {
    const at = '2026-12-10T10:00:00Z';
    const kindle = { source: 'kindle' };
    const stats = statsOf(
      reading({
        sat: [sitting('w1', at, 1), sitting('w1', '2026-12-10T15:00:00Z', 1)],
        pastSat: [
          ...[sitting('w1', '2026-12-10T10:30:00Z', 1, kindle), sitting('w1', at, 1, { ...kindle, heard: true })],
          ...[sitting('w2', '2026-12-10T12:00:00Z', 2, kindle), sitting('w2', '2026-12-10T13:00:00Z', 2, { source: 'storygraph' })],
          sitting('w2', '2026-12-10T14:30:00Z', 1, kindle),
        ],
      }),
      'month',
    );
    expect([stats.readMinutes, stats.heardMinutes]).toEqual([4 * 60, 60]);
    expect(stats.sources).toEqual(['here', 'kindle']);
  });
});

describe('My reading', () => {
  const all = {
    own: [finish('w1', '2026-12-10')],
    past: [past('w2', '2026-03-05', { stars: 4 }), past('w3', '2019-05-03', { stars: 3 }), past('pno', null)],
    sat: [sitting('w1', '2026-12-17T10:00:00Z', 2, { pages: 80 }), sitting('w1', '2026-12-16T10:00:00Z', 1, { heard: true })],
    pastSat: [sitting('w2', '2026-03-04T10:00:00Z', 5, { source: 'kindle' }), sitting('w3', '2019-05-01T10:00:00Z', 7, { source: 'kindle' })],
  };

  it('is of this year', () => {
    const stats = statsOf(reading(all), 'year', { goal: 40 });
    expect(stats).toMatchObject({ finished: 2, goal: 40, readMinutes: 7 * 60, heardMinutes: 60, pagesAnHour: 40, streak: { now: 2, best: 2 } });
    expect(stats.bars).toHaveLength(12);
    expect(stats.bars[2]).toEqual({ on: '2026-03-01', readMinutes: 300, heardMinutes: 0, finished: { kindle: 1 } });
    expect(stats.bars[11]).toEqual({ on: '2026-12-01', readMinutes: 120, heardMinutes: 60, finished: { here: 1 } });
    expect(stats.genres).toEqual([
      { name: 'classics', minutes: 300 },
      { name: 'science-fiction', minutes: 180 },
    ]);
    expect(stats.authors).toEqual([
      { name: 'Jane Austen', books: 1, minutes: 300 },
      { name: 'Frank Herbert', books: 1, minutes: 180 },
    ]);
    expect(stats.best.map(({ title, stars, bookId }) => [title, stars, bookId])).toEqual([
      ['Dune', 5, 7],
      ['Emma', 4, undefined],
    ]);
  });

  it('is of a week, a month or all years', () => {
    const of = (span: 'week' | 'month' | 'all') => statsOf(reading(all), span, { goal: 40 });
    expect(of('week')).toMatchObject({ finished: 0, readMinutes: 120, heardMinutes: 60 });
    expect(of('week').bars.map(({ on }) => on)).toEqual(['2026-12-12', ...[13, 14, 15, 16, 17, 18].map((day) => `2026-12-${day}`)]);
    expect(of('month')).toMatchObject({ finished: 1 });
    expect(of('month').bars).toHaveLength(31);
    expect(of('month')).not.toHaveProperty('goal');
    // Also the one without a day, which is in no bar.
    expect(of('all')).toMatchObject({ finished: 4, readMinutes: 14 * 60 });
    expect(of('all').bars.map(({ on }) => on.slice(0, 4))).toEqual(['2019', '2020', '2021', '2022', '2023', '2024', '2025', '2026']);
    expect(of('all').bars[0].finished).toEqual({ kindle: 1 });
  });

  it('is of one source', () => {
    const stats = statsOf(reading(all), 'year', { source: 'kindle', goal: 40 });
    expect(stats).toMatchObject({ finished: 1, readMinutes: 300, heardMinutes: 0, sources: ['here', 'kindle'] });
    // The goal is for all books, and a history knows no pages.
    expect([stats.goal, stats.pagesAnHour]).toEqual([undefined, undefined]);
  });

  it('puts together what has no genre, and is there when nothing was read', () => {
    const { genres } = statsOf(reading({ sat: [sitting('w1', '2026-12-17T10:00:00Z', 1), sitting('pno', '2026-12-17T12:00:00Z', 1)] }), 'week');
    expect(genres).toEqual([{ name: 'science-fiction', minutes: 60 }, { minutes: 60 }]);
    const nothing = statsOf(reading({}), 'all');
    expect(nothing).toMatchObject({ finished: 0, readMinutes: 0, streak: { now: 0, best: 0 }, genres: [], authors: [], best: [], sources: [] });
    expect(nothing.bars).toHaveLength(1);
  });

  it('has February right', () => {
    expect(spanOf('month', '2028-02-10', '2028-02-10').bars.at(-1)).toBe('2028-02-29');
  });
});

describe('Finished books', () => {
  const books = reading({
    own: [finish('w1', '2026-12-10')],
    past: [past('w2', '2026-12-05', { past: 11 }), past('w3', '2019-05-03'), past('pno', null)],
    sat: [sitting('w1', '2026-12-09T10:00:00Z', 6)],
  });
  const titles = (wish: Parameters<typeof finishedIn>[1]) => finishedIn(books, wish).books.map(({ title }) => title);

  it('are there by month, the last one first', () => {
    const { count, months, years, sources, books: rows } = finishedIn(books, {});
    expect(rows.map(({ title }) => title)).toEqual(['Dune', 'Emma', 'Persuasion', 'Nobody Knows']);
    expect(rows[0]).toMatchObject({ source: 'here', on: '2026-12-10', minutes: 360, bookId: 7 });
    expect(rows[1]).toMatchObject({ source: 'kindle', past: 11, minutes: 0 });
    expect(rows[3].on).toBeUndefined();
    expect(months).toEqual([
      ...[
        { month: '2026-12', books: 2 },
        { month: '2019-05', books: 1 },
        { month: '', books: 1 },
      ],
    ]);
    expect({ count, years, sources }).toEqual({ count: 4, years: [2026, 2019], sources: ['here', 'kindle'] });
  });

  it('are found by name, year and source', () => {
    expect(titles({ text: 'austen EMMA' })).toEqual(['Emma']);
    expect(titles({ year: 2019 })).toEqual(['Persuasion']);
    expect(titles({ source: 'here' })).toEqual(['Dune']);
    expect(titles({ skip: 3 })).toEqual(['Nobody Knows']);
  });
});

describe('What the books say of a taste', () => {
  it('has each book once, with stars before those without, and the last read first', () => {
    const read = reading({
      own: [finish('w2', '2026-01-02'), finish('w3', '2026-12-01')],
      past: [past('w1', '2020-01-01', { stars: 3 }), past('pno', null)],
    });
    const others = [
      { book: 'w3', stars: 1 },
      { book: 'begun', stars: null },
      { book: 'begun', stars: 2.5 },
    ];
    const books = new Map([...read.books, ['begun', { title: 'Not to the end', author: 'Somebody' }]]);
    const signals = signalsOf({ ...read, books }, others);
    expect(signals.map(({ title, stars, finished, at }) => [title, stars, finished, at && new Date(at).getUTCFullYear()])).toEqual([
      // What was given in the library goes before what a history says.
      ['Dune', 5, true, 2020],
      ['Not to the end', 2.5, false, undefined],
      ['Persuasion', undefined, true, 2026],
      ['Emma', undefined, true, 2026],
      ['Nobody Knows', undefined, true, undefined],
    ]);
  });
});

describe('The week and the year at a glance', () => {
  it('has the last seven days, the week before and the goal', () => {
    const all = {
      own: [finish('w1', '2026-12-10')],
      past: [past('w2', '2026-02-10'), past('w3', '2026-03-10', { source: 'said' }), past('pno', '2025-03-10')],
      sat: [
        sitting('w1', '2026-12-18T10:00:00Z', 1),
        sitting('w1', '2026-12-12T10:00:00Z', 2, { heard: true }),
        sitting('w1', '2026-12-11T10:00:00Z', 0.5),
        sitting('w1', '2026-12-05T10:00:00Z', 1),
        sitting('w1', '2026-12-04T10:00:00Z', 4),
      ],
    };
    const { days, ...rest } = weekOf(reading(all), 40);
    expect(rest).toEqual({ minutes: 180, before: 90, year: 2026, finished: 3, goal: 40, brought: [{ source: 'kindle', books: 1 }] });
    expect(days).toHaveLength(7);
    expect([days[0], days[1], days[6]]).toEqual([
      { on: '2026-12-12', minutes: 120 },
      { on: '2026-12-13', minutes: 0 },
      { on: '2026-12-18', minutes: 60 },
    ]);
  });

  it('is nothing for somebody new', () => {
    expect(weekOf(reading({}))).toMatchObject({ minutes: 0, before: 0, finished: 0, brought: [] });
    expect(weekOf(reading({}))).not.toHaveProperty('goal');
  });
});
