import type { RequestUser } from '../../common/types/request-user';
import { digestOf, keptOf, sharedBookOf, type SharedBook } from './shared';
import { SharedService } from './shared.service';

const reader = { id: 7 } as RequestUser;
const kept = (each: SharedBook) => keptOf(each, Date.now());
const book = (title: string, more: Partial<SharedBook> = {}): SharedBook => ({
  ...{ title, author: 'Somebody', finished: true, opened: true, forChildren: false, counts: true, genres: [], sittings: [] },
  ...more,
});

function sharedWith({ said = [] as SharedBook[], settledAs = null as number | null, likings = {} } = {}) {
  const repository = {
    ...{ of: vi.fn().mockResolvedValue({ id: 'a', removed: [3] }), keepHome: vi.fn(), forgetDeleted: vi.fn() },
  };
  const history = {
    digests: vi.fn().mockResolvedValue([{ id: 4, format: 'kindle', digest: 'd' }]),
    whole: vi.fn().mockResolvedValue({
      history: { id: 4, format: 'kindle', name: 'Kindle.zip', buys: true, books: 1 },
      books: [{ ...keptOf(book('Dune', { stars: 4 })), settledAs }],
      digest: 'd',
    }),
    take: vi.fn().mockResolvedValue({ id: 4, digest: 'e' }),
    remove: vi.fn(),
  };
  const saidBooks = { all: vi.fn().mockResolvedValue(said.map(kept)), replace: vi.fn().mockResolvedValue(said.map(kept)) };
  const works = {
    get: vi.fn((ids: number[]) => Promise.resolve(new Map(ids.filter((id) => id > 0 && id < 9).map((id) => [id, { id: id === 2 ? 1 : id }])))),
  };
  const taste = { said: vi.fn().mockResolvedValue({ words: '', likes: [], never: [], popular: 2, ...likings }) };
  const opinions = { digest: vi.fn().mockResolvedValue('o') };
  const service = new SharedService(repository as never, history as never, saidBooks as never, opinions as never, taste as never, works as never);
  return { service, repository, history, said: saidBooks };
}

describe('What a phone is told', () => {
  it('is what there is, by what it was made of', async () => {
    const { service } = sharedWith();
    expect(await service.now(reader)).toEqual({
      ...{ id: 'a', removed: [3], histories: [{ id: 4, format: 'kindle', digest: 'd' }] },
      ...{ taste: { words: '', likes: [], never: [], popular: 2 }, said: digestOf([]), opinions: 'o' },
    });
  });

  it('has the genres by the names that the app has for them', async () => {
    const likes = [
      { kind: 'Genre', name: 'children' },
      { kind: 'Author', name: 'children' },
    ];
    expect((await sharedWith({ likings: { likes } }).service.now(reader)).taste.likes.map(({ name }) => name)).toEqual([
      "Children's books",
      'children',
    ]);
  });

  it('has a key only for a book that the reader settled, by its name of now', async () => {
    const plain = await sharedWith().service.one(reader, 4);
    expect(plain).toEqual({ format: 'kindle', name: 'Kindle.zip', buys: true, digest: 'd', books: [book('Dune', { stars: 4 })] });
    expect((await sharedWith({ settledAs: 2 }).service.one(reader, 4)).books[0].key).toBe('w1');
    expect((await sharedWith({ settledAs: 99 }).service.one(reader, 4)).books[0]).not.toHaveProperty('key');
  });

  it('says by hand what the reader said, with the same digest each time', async () => {
    const { service } = sharedWith({ said: [book('Emma')] });
    const all = await service.allSaid(reader);
    expect(all).toMatchObject({ format: 'said', books: [{ title: 'Emma' }] });
    expect((await service.now(reader)).said).toBe(all.digest);
  });
});

describe('What a phone tells', () => {
  it('is kept with the works that the keys are of', async () => {
    const { service, history } = sharedWith();
    const books = [book('Dune', { key: 'w2' }), book('Emma', { key: 'w99' }), book('Ulysses')];
    await service.keep(reader, { format: 'kindle', name: '', buys: false, books, based: 'd' }, 4);
    const [, to, kept] = history.take.mock.calls[0] as [object, object, { workId?: number }[]];
    expect(to).toEqual({ id: 4, format: 'kindle', name: '', buys: false, based: 'd' });
    expect(kept.map(({ workId }) => workId)).toEqual([1, undefined, undefined]);
    await service.remove(reader, 4);
    expect(history.remove).toHaveBeenCalledWith(reader, 4);
  });

  it('replaces what was said only when that is what the phone knew', async () => {
    const there = [book('Emma')];
    const { service, said } = sharedWith({ said: there });
    const { digest } = await service.allSaid(reader);
    expect(await service.keepSaid(reader, { format: 'said', name: '', buys: false, books: [], based: digest })).toEqual({ digest });
    const isBase = (said.replace.mock.calls[0] as [object, object, (there: object[]) => boolean])[2];
    expect(isBase(there.map(kept))).toBe(true);
    expect(isBase([])).toBe(false);
  });

  it('is how its Home is arranged', async () => {
    const { service, repository } = sharedWith();
    await service.keepHome(reader, ['Week']);
    expect(repository.keepHome).toHaveBeenCalledWith(7, ['Week']);
    await service.forgetDeleted();
    expect(repository.forgetDeleted).toHaveBeenCalled();
  });
});

describe('A book on its way', () => {
  it('comes back as it went', () => {
    const sittings = [{ startedAt: 1, endedAt: 2, millis: 1, heard: true }];
    const all = book('Dune', { ...{ isbn: '1', series: 'Dune', startedOn: '2025-05-01', finishedOn: '2025-05-03', stars: 4, minutes: 9 }, sittings });
    expect(sharedBookOf(kept(all))).toEqual(all);
  });

  it('leaves out hours that never were', () => {
    const sitting = { startedAt: 1, endedAt: 2, millis: 1, heard: true };
    const never = [
      { ...sitting, endedAt: 8.64e15 },
      { ...sitting, startedAt: 101, endedAt: 102 },
      { ...sitting, millis: 5 },
    ];
    expect(keptOf(book('Dune', { sittings: [...never, sitting] }), 100).sittings).toEqual([sitting]);
  });

  it('has no zero character, which the database has no place for', () => {
    expect(kept(book(' Du\0ne ')).past.title).toBe('Dune');
  });
});
