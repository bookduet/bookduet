import type { ShownBook } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import type { Signal } from '../reading/reading';
import { keyOf } from '../works/work';
import type { OwnBook } from './home.repository';
import { HomeService } from './home.service';

const reader = { id: 7 } as RequestUser;
const NOW = Date.parse('2026-12-18T12:00:00Z');
const MINUTE = 60_000;
const ago = (minutes: number) => new Date(NOW - minutes * MINUTE);

type There = Partial<{
  home: object;
  onPhone: string[];
  open: object[];
  own: Partial<OwnBook>[];
  marked: object[];
  read: Partial<Signal>[];
  works: Record<number, object>;
  numbers: { bookId: number; name: string; number: number }[];
  shown: Record<number, Partial<ShownBook>>;
}>;

/** Home over a database that has `there`. */
function homeWith({ home, onPhone, open = [], own = [], marked = [], read = [], works = {}, numbers = [], shown = {} }: There) {
  const books = own.map((book) => ({ workId: null, title: null, author: null, authorId: null, wantedAt: null, ...book }));
  const all = new Map(
    Object.entries(works).map(([id, work]) => [Number(id), { id: Number(id), authorId: null, series: {}, seriesKeys: [], number: null, ...work }]),
  );
  const repository = {
    ...{ arrangement: vi.fn().mockResolvedValue(home ?? null), arrange: vi.fn().mockResolvedValue(undefined) },
    onPhone: vi.fn().mockResolvedValue(onPhone ?? null),
    ...{ lastOpen: vi.fn().mockResolvedValue(open), added: vi.fn().mockResolvedValue(books), shelved: vi.fn().mockResolvedValue(books) },
    ...{ marked: vi.fn().mockResolvedValue(marked), unreadBy: vi.fn().mockResolvedValue(books), unreadIn: vi.fn().mockResolvedValue(books) },
    writers: vi.fn().mockResolvedValue([
      { id: 31, name: 'Zelazny, Roger' },
      { id: 32, name: 'Somebody Else' },
    ]),
    series: vi.fn().mockResolvedValue([
      { id: 41, name: 'The Amber' },
      { id: 42, name: 'Discworld' },
    ]),
    numbers: vi.fn((ids: number[]) => Promise.resolve(numbers.filter(({ bookId }) => ids.includes(bookId)))),
  };
  const asked = vi.fn((ids: number[]) => Promise.resolve(ids.map((id) => ({ id }))));
  const service = new HomeService(
    repository as never,
    { signals: vi.fn().mockResolvedValue(read.map((each) => ({ title: '', author: 'Roger Zelazny', finished: true, ...each }))) } as never,
    { owned: vi.fn().mockResolvedValue({}) } as never,
    {
      of: vi.fn((_: unknown, asked: { id: number }[]) =>
        Promise.resolve(asked.map(({ id }) => ({ key: keyOf(id), title: `Work ${id}`, state: 'Yours', ...shown[id] }))),
      ),
    } as never,
    {
      get: vi.fn((ids: number[]) => Promise.resolve(new Map(ids.flatMap((id) => (all.has(id) ? [[id, all.get(id)]] : []))))),
      inOrder: asked,
    } as never,
    { usedBy: vi.fn().mockResolvedValue([]) } as never,
  );
  return { service, repository, asked };
}
const titles = (books: ShownBook[]) => books.map(({ title }) => title);

describe('What Home shows of the library', () => {
  it('is arranged as the reader wants it', async () => {
    expect((await homeWith({}).service.arrangement(7)).parts).toHaveLength(7);
    const { service, repository } = homeWith({ home: { parts: ['Weather', 'Week'], list: { country: 'GB', id: 'a' } } });
    expect(await service.arrangement(7)).toEqual({ parts: ['Week'], list: { country: 'GB', id: 'a' } });
    await service.arrange(7, { parts: ['Pick'], list: { country: 'de', id: 'b' } });
    expect(repository.arrange).toHaveBeenLastCalledWith(7, { parts: ['Pick'], list: { country: 'DE', id: 'b' } });
    await service.arrange(7, { parts: [] });
    expect(repository.arrange).toHaveBeenLastCalledWith(7, { parts: [] });
  });

  it('says how the phone is arranged, as far as a website has the same', async () => {
    const { service } = homeWith({ onPhone: ['Week', 'Scan', 'Continue'] });
    expect((await service.arrangement(7)).onPhone).toEqual(['Week', 'Continue']);
    expect(await homeWith({ onPhone: ['Scan'] }).service.arrangement(7)).not.toHaveProperty('onPhone');
  });

  it('says where a book was last open', async () => {
    const open = [
      { bookId: 1, anywhere: ago(19), onPhone: ago(20) },
      { bookId: 2, anywhere: ago(5), onPhone: ago(20) },
      { bookId: 3, anywhere: null, onPhone: ago(9) },
      { bookId: 4, anywhere: ago(7), onPhone: null },
      { bookId: 5, anywhere: null, onPhone: null },
    ];
    expect((await homeWith({ open }).service.lastOpen(reader)).map(({ bookId, at, onPhone }) => [bookId, (NOW - at) / MINUTE, onPhone])).toEqual([
      [1, 19, true],
      [2, 5, false],
      [3, 9, true],
      [4, 7, false],
    ]);
  });

  it('has a book once, however many copies there are, and one that no site knows', async () => {
    const own = [{ bookId: 1, workId: 5 }, { bookId: 2, workId: 5 }, { bookId: 3, title: 'Ours', author: 'Me' }, { bookId: 4 }];
    expect(await homeWith({ own }).service.added(reader)).toMatchObject([
      { key: 'w5', title: 'Work 5' },
      { key: 'b3', title: 'Ours', author: 'Me', bookId: 3, state: 'Yours' },
      { key: 'b4', title: '', author: '' },
    ]);
  });

  it('has what is wanted, the last one said first, without what was read since', async () => {
    const own = [
      { bookId: 1, workId: 5, wantedAt: ago(9) },
      { bookId: 2, title: 'Ours', wantedAt: null },
    ];
    const marked = [
      { workId: 6, at: ago(3) },
      { workId: 7, at: ago(1) },
      { workId: 5, at: ago(2) },
    ];
    const { service } = homeWith({ own, marked, shown: { 7: { state: 'Read' } } });
    expect(titles(await service.wanted(reader))).toEqual(['Work 5', 'Work 6', 'Ours']);
  });

  it('looks only at the last that are wanted, however many there are', async () => {
    const marked = Array.from({ length: 1000 }, (_, at) => ({ workId: 1000 + at, at: ago(at) }));
    const { service, asked } = homeWith({
      marked,
      shown: Object.fromEntries(marked.slice(0, 50).map(({ workId }) => [workId, { state: 'Read' as const }])),
    });
    expect(titles(await service.wanted(reader))).toEqual(marked.slice(50, 70).map(({ workId }) => `Work ${workId}`));
    expect(asked.mock.calls.flatMap(([ids]) => ids).length).toBeLessThan(150);
  });

  it('has a few of each author, the best first', async () => {
    const read = [{ key: 'w1' }, { key: 'w2' }, { key: 'w3', author: 'Terry Pratchett' }, { bookId: 9, author: '' }, { key: 'w4', finished: false }];
    const own = [
      ...[11, 12, 13, 14].map((workId) => ({ bookId: workId, workId, authorId: 21 })),
      { bookId: 15, workId: 15, author: 'Pratchett, Terry' },
      { bookId: 1, workId: 1, authorId: 21 },
      { bookId: 16, workId: 16, authorId: 21 },
    ];
    const shown = { 12: { score: 4.5, ratings: 9000 }, 13: { score: 3, ratings: 9000 }, 16: { mark: 'Never' as const } };
    const { service, repository } = homeWith({ read, own, shown, works: { 1: { authorId: 21 }, 2: { authorId: 21 }, 3: {} } });
    expect(titles(await service.byAuthorsRead(reader))).toEqual(['Work 12', 'Work 15', 'Work 13', 'Work 11']);
    expect(repository.unreadBy).toHaveBeenCalledWith(7, {}, [21], [31]);
    expect(await homeWith({ own }).service.byAuthorsRead(reader)).toEqual([]);
  });

  it('has the next part, by the numbers of the library or else of a site', async () => {
    const read = [
      { key: 'w1', bookId: 1, title: 'Nine Princes', at: 5 },
      { bookId: 8, title: 'Guards', author: 'Terry Pratchett', at: 9 },
    ];
    const works = {
      1: { series: { en: 'Amber' }, seriesKeys: ['amber', 'amberu'], number: 1 },
      2: { series: {}, seriesKeys: ['amberu'], number: 2, author: 'Roger Zelazny', title: 'Avalon' },
    };
    const numbers = [
      { bookId: 8, name: 'Discworld', number: 8 },
      { bookId: 3, name: 'Discworld', number: 9 },
    ];
    const own = [
      { bookId: 2, workId: 2 },
      { bookId: 3, title: 'Eric', author: 'Terry Pratchett' },
    ];
    const { service, repository } = homeWith({ read, works, numbers, own });
    expect((await service.next(reader)).map(({ book: { title }, ...rest }) => [title, rest])).toEqual([
      ['Eric', { series: 'Discworld', number: 9, after: 'Guards' }],
      ['Work 2', { series: 'Amber', number: 2, after: 'Nine Princes' }],
    ]);
    expect(repository.unreadIn).toHaveBeenCalledWith(7, {}, ['amber', 'amberu', 'discvorld'], [41, 42]);
    const refused = homeWith({ read, works, numbers, own, shown: { 2: { mark: 'Never' } } }).service;
    expect((await refused.next(reader)).map(({ after }) => after)).toEqual(['Guards']);
    expect(await homeWith({ read: [{ key: 'w9' }], own }).service.next(reader)).toEqual([]);
  });
});
