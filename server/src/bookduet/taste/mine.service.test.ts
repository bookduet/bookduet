import type { RequestUser } from '../../common/types/request-user';
import type { Signal } from '../reading/reading';
import { Turns } from '../history/turns';
import { MineService } from './mine.service';

const reader = { id: 7 } as RequestUser;
const said = { words: 'с юмором', likes: [], never: [], popular: 2 };
const signal = (title: string, author: string, more: Partial<Signal> = {}): Signal => ({ title, author, finished: true, ...more });

function mineWith({ signals = [] as Signal[], out = [] as number[], rows = [] as object[], states = {} as Record<string, string> } = {}) {
  const repository = {
    said: vi.fn().mockResolvedValue(said),
    say: vi.fn().mockResolvedValue(undefined),
    countOut: vi.fn().mockResolvedValue(3),
    worksOut: vi.fn().mockResolvedValue(out),
    keptOut: vi.fn().mockResolvedValue([
      { workId: 1, past: null, title: 'Dull', author: 'A' },
      { workId: null, past: 12, title: 'The Gruffalo', author: 'B' },
    ]),
  };
  const taste = { suggestions: vi.fn().mockResolvedValue({ rows }) };
  const history = {
    all: vi.fn().mockResolvedValue([
      { id: 1, isDone: true },
      { id: 2, isDone: false },
    ]),
    correct: vi.fn().mockResolvedValue(true),
  };
  const shelf = {
    of: vi.fn().mockResolvedValue(
      new Map([
        [1, { bookId: 10 }],
        [2, { mark: 'Want' }],
      ]),
    ),
    owned: vi.fn().mockResolvedValue({ libraryIds: [3] }),
    mark: vi.fn().mockResolvedValue(undefined),
  };
  const shown = {
    books: vi
      .fn()
      .mockImplementation((_user: unknown, all: { key: string; author: string }[]) =>
        Promise.resolve(new Map(all.map((book) => [book.key, { ...book, state: states[book.key] }]))),
      ),
  };
  const known = new Map([
    [1, { id: 1, title: 'Dune', author: 'Frank Herbert', cover: 'cover1', authorId: 70 }],
    [5, { id: 5, title: 'Life of Pi', author: 'Yann Martel', authorId: 80 }],
    [6, { id: 6, title: 'Beatrice and Virgil', author: 'Yann Martel', authorId: 80 }],
  ]);
  const works = {
    get: vi.fn().mockImplementation((ids: number[]) => Promise.resolve(new Map(ids.flatMap((id) => (known.has(id) ? [[id, known.get(id)]] : []))))),
  };
  const service = new MineService(
    ...([
      repository,
      taste,
      { signals: vi.fn().mockResolvedValue(signals) },
      history,
      shelf,
      shown,
      works,
      new Turns(),
    ] as unknown as ConstructorParameters<typeof MineService>),
  );
  return { service, repository, taste, history, shelf };
}
const asked = { languages: ['en'], language: 'en', mine: false };

describe('My taste', () => {
  it('is what was said, the histories that count and how many books are out', async () => {
    const { service, repository } = mineWith();
    expect(await service.of(reader)).toEqual({ ...said, histories: [{ id: 1, isDone: true }], keptOut: 3 });
    await service.change(reader, { popular: 1 });
    expect(repository.say).toHaveBeenCalledWith(7, { popular: 1 });
    // From the app, which has the genres by name.
    const [named, id] = ['Fantasy', 'fantasy'].map((name) => ({ kind: 'Genre' as const, name }));
    await service.change(reader, { likes: [named, id], never: [{ kind: 'Theme', name: 'Fantasy' }] });
    expect(repository.say).toHaveBeenLastCalledWith(7, { likes: [id], never: [{ kind: 'Theme', name: 'Fantasy' }] });
  });

  it('lists what is kept out and brings it back, by its work or in its history', async () => {
    const { service, shelf, history } = mineWith();
    expect(await service.keptOut(reader, { skip: 0 })).toEqual({
      books: [
        { title: 'Dull', author: 'A', past: undefined, key: 'w1', cover: 'cover1', bookId: 10 },
        { title: 'The Gruffalo', author: 'B', past: 12, key: undefined, cover: undefined, bookId: undefined },
      ],
      count: 2,
    });
    expect(await service.keptOut(reader, { text: 'gruffalo b', skip: 0 })).toMatchObject({ books: [{ past: 12 }], count: 1 });
    expect(await service.keptOut(reader, { skip: 1 })).toMatchObject({ books: [{ past: 12 }], count: 2 });
    await service.bringBack(reader, { key: 'w1' });
    expect(shelf.mark).toHaveBeenCalledWith(7, 1, null);
    await service.bringBack(reader, { past: 12 });
    expect(history.correct).toHaveBeenCalledWith(7, 12, { counts: true });
    await expect(service.bringBack(reader, { key: 'w9' })).rejects.toThrow('There is no such book');
    history.correct.mockResolvedValue(false);
    await expect(service.bringBack(reader, { past: 13 })).rejects.toThrow('There is no such book');
  });
});

describe('Suggestions for a reader', () => {
  it('come from what they read, but not from what they refused', async () => {
    const signals = [signal('Dune', 'Frank Herbert', { key: 'w1', stars: 5, at: 9 }), signal('Dull', 'A', { key: 'w2' }), signal('', '')];
    const { service, taste } = mineWith({ signals, out: [2] });
    expect((await service.forYou(reader, asked)).from).toBe(1);
    const [userId, wish, { within, language }] = taste.suggestions.mock.calls[0] as [
      number,
      { taste: object; languages: string[] },
      Record<string, unknown>,
    ];
    expect([userId, wish.languages, within, language]).toEqual([7, ['en'], undefined, 'en']);
    expect(wish.taste).toEqual({
      ...said,
      past: [{ book: { title: 'Dune', author: 'Frank Herbert', key: 'w1' }, stars: 5, finished: true, at: 9 }],
      hidden: ['w2'],
    });
  });

  it('say how many books of the author were liked, and leave out those that were begun', async () => {
    const signals = [
      ...[
        signal('Dune', 'Frank Herbert', { stars: 4 }),
        signal('Dune Messiah', 'FRANK HERBERT'),
        signal('Whipping Star', 'Frank Herbert', { stars: 2 }),
      ],
      signal('Begun', 'Frank Herbert', { finished: false }),
    ];
    const pick = {
      id: 'pick',
      kind: 'Pick',
      books: [
        { key: 'w3', author: 'Frank Herbert', because: ['Frank Herbert'], themes: [] },
        { key: 'w7', author: 'Frank Herbert', because: ['Dune'] },
        { key: 'w4', author: 'B' },
      ],
    };
    const short = { id: 'short', kind: 'Short', books: [{ key: 'w4', author: 'B' }] };
    const { service } = mineWith({ signals, rows: [pick, short], states: { w4: 'Reading' } });
    const { rows } = await service.forYou(reader, asked);
    expect(rows.map(({ id, books }) => [id, books.map(({ key, likedByAuthor, because }) => [key, likedByAuthor, because])])).toEqual([
      [
        'pick',
        [
          ['w3', 2, ['Frank Herbert']],
          ['w7', undefined, ['Dune']],
        ],
      ],
    ]);
  });

  it('know the author by any name: the library has the one, and a site the other', async () => {
    const signals = [signal('Жизнь Пи', 'Янн Мартел', { key: 'w5' }), signal('Without a key', 'Frank Herbert')];
    const pick = {
      ...{ id: 'pick', kind: 'Pick' },
      books: [
        { key: 'w6', author: 'Yann Martel', because: ['Yann Martel'] },
        { key: 'w9', author: 'Herbert, Frank', because: ['Herbert, Frank'] },
        // The reader's own, by the name it has there.
        { key: 'w6', author: 'Янн Мартел', because: ['Yann Martel'] },
        { key: 'w6', author: 'Yann Martel', because: ['1984'] },
      ],
    };
    const { service } = mineWith({ signals, rows: [pick] });
    expect((await service.forYou(reader, asked)).rows[0].books.map(({ likedByAuthor }) => likedByAuthor)).toEqual([1, 1, 1, undefined]);
  });

  it('say why one book is for the reader, by the row that says the most', async () => {
    const book = { key: 'w1', author: 'Frank Herbert' };
    const rows = [
      { id: 'because:w5', kind: 'BecauseOf', books: [{ ...book, because: ['Emma'] }] },
      { id: 'pick', kind: 'Pick', books: [{ ...book, because: ['Frank Herbert'], themes: ['politics'] }] },
    ];
    const { service, taste } = mineWith({ rows, signals: [signal('Dune', 'Frank Herbert')] });
    expect(await service.why(reader, 'w1', 'en')).toEqual({ because: ['Frank Herbert'], themes: ['politics'], likedByAuthor: 1 });
    expect(taste.suggestions.mock.calls[0][1]).toMatchObject({ languages: [], among: [{ title: 'Dune', key: 'w1' }] });
    taste.suggestions.mockResolvedValue({ rows: [] });
    expect(await service.why(reader, 'w1')).toEqual({});
    await expect(service.why(reader, 'w9')).rejects.toThrow('There is no such book');
  });

  it('keep to the libraries of the reader when asked', async () => {
    const { service, taste } = mineWith();
    await service.forYou(reader, { ...asked, mine: true });
    const { within } = taste.suggestions.mock.calls[0][2] as { within: { owned: object; has: (ids: number[]) => Promise<Set<number>> } };
    expect(within.owned).toEqual({ libraryIds: [3] });
    expect(await within.has([1, 2])).toEqual(new Set([1]));
  });
});
