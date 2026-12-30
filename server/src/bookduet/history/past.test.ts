import { found, type FoundPast } from './files/found';
import { apart, booksOf, countsAtFirst, isEqual, isSameHistory, renewed, type Kept } from './past';

// The app's tests in HistoriesTest.kt and BroughtAgainTest.kt expect the same.

const NOW = Date.UTC(2026, 11, 30);
const read = found({ title: 'Чайка', author: 'Антон Чехов', finished: true, stars: 4 });
const opened = found({ title: 'Emma', author: 'Jane Austen', opened: true });
const bought = found({ title: 'Persuasion', author: 'Jane Austen' });
const childrens = found({ title: 'The Gruffalo', author: 'Julia Donaldson', finished: true });
const sitting = (from: number, to: number, heard = false) => ({ startedAt: from, endedAt: to, millis: to - from, heard });

const books = (...all: FoundPast[]) => booksOf(all, NOW);
const kept = (...all: FoundPast[]) => renewed([], books(...all)).kept;
const again = (old: Kept[], ...all: FoundPast[]) => renewed(old, books(...all));
const named = (all: Kept[], title: string) => all.find(({ past }) => past.title === title)!;

describe('A history that comes for the first time', () => {
  it('counts what was read or begun, except by children', () => {
    expect(kept(read, opened, bought, childrens).map(({ past, counts }) => [past.title, counts])).toEqual([
      ['Чайка', true],
      ['Emma', true],
      ['Persuasion', false],
      ['The Gruffalo', false],
    ]);
    expect(countsAtFirst(kept({ ...bought, stars: 3 })[0].past)).toBe(true);
  });

  it('has a book once that is in the file twice', () => {
    const [one, ...others] = kept(
      { ...read, startedOn: '2024-02-01', finishedOn: '2024-03-01', minutes: 5, sittings: [sitting(1, 10)] },
      { ...read, author: 'Чехов, Антон', stars: null, startedOn: '2024-01-01', finishedOn: '2025-03-01', minutes: 9, sittings: [sitting(5, 20)] },
    );
    expect(others).toEqual([]);
    expect(one.past).toMatchObject({ startedOn: '2024-01-01', finishedOn: '2025-03-01', minutes: 9, stars: 4 });
    expect(one.sittings).toEqual([sitting(1, 10)]);
  });

  it('takes no day that is yet to come, and no sitting that can not have been', () => {
    const [{ past, sittings }] = kept({
      ...read,
      finishedOn: '2062-01-01',
      sittings: [sitting(0, 5), sitting(NOW + 1, NOW + 5), sitting(1, 90_000_000), { ...sitting(1, 5), millis: 6 }, sitting(100, 200)],
    });
    expect([past.finishedOn, past.finished]).toEqual([null, true]);
    expect(sittings).toEqual([sitting(100, 200)]);
    expect(kept(found({ title: ' ', author: 'X' }))).toEqual([]);
  });

  it('calls a book by its plain title', () => {
    const [{ past }] = kept(found({ title: 'Time of Silence: Hunter 2', author: 'A. B.', series: 'The Hunter' }));
    expect([past.title, past.same]).toEqual(['Time of Silence', 'time of silence|a b']);
  });
});

it('writes nothing that a database can not keep', () => {
  const [{ past }] = kept(found({ title: 'Em\0ma', author: 'A\0', series: 'S\0', genres: ['G\0'] }));
  expect(past).toMatchObject({ title: 'Emma', author: 'A', series: 'S', genres: ['G'] });
});

describe('A history that is sent twice', () => {
  const two = kept(read, { ...opened, sittings: [sitting(1, 2), sitting(3, 4)] });

  it('is the same in any order', () => {
    const [first, second] = two;
    expect(isEqual(two, [{ ...second, sittings: [...second.sittings].reverse() }, first])).toBe(true);
  });

  it('is another when anything in it is', () => {
    const [first, second] = two;
    for (const other of [
      [first],
      [first, { ...second, counts: false }],
      [first, { ...second, sittings: [sitting(1, 2)] }],
      [first, { ...second, past: { ...second.past, stars: 1 } }],
    ])
      expect(isEqual(two, other)).toBe(false);
  });
});

describe('A history that comes again', () => {
  it('is the same when most of its books are', () => {
    const same = ['a', 'b', 'c', 'd'];
    const has = (...names: string[]) => new Map(names.map((name) => [name, 1]));
    expect(isSameHistory(same, has('a', 'b', 'x', 'y'))).toBe(true);
    expect(isSameHistory(same, has('a', 'x', 'y', 'z'))).toBe(false);
    expect(isSameHistory(same, has('a'))).toBe(true);
    expect(isSameHistory([], has('a'))).toBe(false);
  });

  it('adds what is new and keeps what the reader chose', () => {
    const old = kept(read, opened, bought);
    named(old, 'Emma').counts = false;
    const { kept: now, gone } = again(old, { ...read, stars: 5 }, opened, { ...bought, opened: true }, childrens);
    expect(gone).toEqual([]);
    expect(now).toHaveLength(4);
    expect(named(now, 'Чайка').past.stars).toBe(5);
    // Opened since: it counts now, as the reader never said that it shouldn't.
    expect(now.map(({ past, counts }) => [past.title, counts])).toEqual([
      ['Чайка', true],
      ['Emma', false],
      ['Persuasion', true],
      ['The Gruffalo', false],
    ]);
  });

  it('is taken at its word when it is the whole history', () => {
    const on = { ...read, startedOn: '2024-02-01', finishedOn: '2024-03-01', minutes: 5, sittings: [sitting(1, 10), sitting(20, 30)] };
    const many = Array.from({ length: 10 }, (_, at) => found({ title: `Book ${at}`, author: 'A', opened: true }));
    const old = kept(on, ...many);
    const { kept: now, gone } = again(old, { ...on, finishedOn: '2024-02-20', sittings: [sitting(5, 9)] }, ...many.slice(1));
    expect(gone).toEqual(['book 0|a']);
    expect(named(now, 'Чайка').past.finishedOn).toBe('2024-02-20');
    expect(named(now, 'Чайка').sittings).toEqual([sitting(5, 9)]);
    // A file without stars says nothing of them.
    expect(named(again(old, { ...on, stars: null }, ...many).kept, 'Чайка').past.stars).toBe(4);
  });

  it('only adds to it when it knows less', () => {
    const on = { ...read, finishedOn: '2024-03-01', sittings: [sitting(5, 10)] };
    const old = kept(on, opened);
    const { kept: now, gone } = again(old, { ...on, finishedOn: null, sittings: [] });
    expect(gone).toEqual([]);
    expect(named(now, 'Чайка')).toMatchObject({ past: { finishedOn: '2024-03-01' }, sittings: [sitting(5, 10)] });
    const more = again(old, { ...on, finishedOn: null, sittings: [sitting(1, 12), sitting(12, 20)] });
    expect(named(more.kept, 'Чайка').sittings).toEqual([sitting(5, 10), sitting(12, 20)]);
  });
});

it('compares many sittings at once', () => {
  const sittings = (from: number) => Array.from({ length: 200_000 }, (_, at) => sitting(from + at * 10, from + at * 10 + 4));
  const old = [{ ...kept(read)[0], sittings: sittings(1) }];
  // Every other one of these is at the same time as one that is there.
  const more = [...sittings(3), ...sittings(2_000_001)].filter((_, at) => at % 2 === 0);
  expect(again(old, { ...read, sittings: more }).kept[0].sittings).toHaveLength(300_000);
});

it('tells the same time once, but reading and listening apart', () => {
  expect(apart([sitting(5, 9), sitting(1, 6), sitting(9, 12), sitting(2, 4, true)])).toEqual([sitting(1, 6), sitting(9, 12), sitting(2, 4, true)]);
});
