import type { RequestUser } from '../../common/types/request-user';
import { found } from '../history/files/found';
import { booksOf } from '../history/past';
import { Turns } from '../history/turns';
import { SaidService } from './said.service';

const reader = { id: 7 } as RequestUser;
const dune = { id: 1, title: 'Dune', author: 'Frank Herbert' };

type Said = Partial<{ there: boolean; known: boolean; theirs: boolean; kept: object[]; marked: number[]; rated: object[] }>;

function saidWith({ there = false, known = true, theirs = true, kept = [], marked = [], rated = [] }: Said = {}) {
  const history = {
    all: vi.fn().mockResolvedValue(there ? [{ id: 4 }] : []),
    save: vi.fn().mockResolvedValue(4),
    use: vi.fn().mockResolvedValue(undefined),
    called: vi.fn().mockResolvedValue(55),
    link: vi.fn().mockResolvedValue(undefined),
    kept: vi.fn().mockResolvedValue(kept),
    unlinked: vi.fn().mockResolvedValue([{ id: 56, title: 'Emma', author: '', isbn: null }]),
    correct: vi.fn().mockResolvedValue(theirs),
    workOf: vi.fn().mockResolvedValue(known ? 3 : undefined),
    linkByName: vi.fn().mockResolvedValue(undefined),
    worksIn: vi.fn().mockResolvedValue(
      new Map([
        ['dune', 1],
        ['emma', 2],
      ]),
    ),
  };
  const works = {
    get: vi.fn().mockImplementation(([id]: number[]) => Promise.resolve(new Map(id === 1 ? [[1, dune]] : []))),
    of: vi.fn().mockResolvedValue([known ? { id: 3 } : null]),
  };
  const reading = { marked: vi.fn().mockResolvedValue(marked), rated: vi.fn().mockResolvedValue(rated) };
  const shelf = { mark: vi.fn().mockResolvedValue(undefined) };
  const stars = { keep: vi.fn().mockResolvedValue(undefined) };
  const said = new SaidService(history as never, works as never, reading as never, shelf as never, stars as never, new Turns());
  return { said, history, shelf, stars };
}

describe('A book that the reader says they read', () => {
  it('begins a history of its own, which counts at once', async () => {
    const { said, history } = saidWith();
    await said.add(reader, { key: 'w1', finishedOn: '2025-05-03', stars: 4 });
    const [to, [{ past, counts }]] = history.save.mock.calls[0] as [object, { past: object; counts: boolean }[]];
    expect(to).toEqual({ id: undefined, userId: 7, format: 'said', name: '', buys: false });
    expect(past).toMatchObject({ title: 'Dune', author: 'Frank Herbert', finished: true, finishedOn: '2025-05-03', stars: 4 });
    expect(counts).toBe(true);
    expect(history.use).toHaveBeenCalledWith(4);
    expect(history.link).toHaveBeenCalledWith([{ id: 55, workId: 1 }]);
  });

  it('is added to the others by its name alone', async () => {
    const { said, history } = saidWith({ there: true });
    await said.add(reader, { title: ' My zine ', author: ' A friend ' });
    expect(history.save.mock.calls[0][0]).toMatchObject({ id: 4 });
    expect(history.use).not.toHaveBeenCalled();
    expect(history.link).toHaveBeenCalledWith([{ id: 55, workId: 3 }]);

    const nobody = saidWith({ known: false });
    await nobody.said.add(reader, { title: 'My zine' });
    expect(nobody.history.link).not.toHaveBeenCalled();
  });

  it('needs a name that is one, and a day that was', async () => {
    const { said, history } = saidWith();
    await expect(said.add(reader, { title: '  ' })).rejects.toThrow('A book needs a name');
    await expect(said.add(reader, { title: 'Dune', finishedOn: '2999-01-01' })).rejects.toThrow('Nobody finished a book tomorrow');
    await expect(said.add(reader, { key: 'w2' })).rejects.toThrow('There is no such book');
    expect(history.save).not.toHaveBeenCalled();
  });
});

describe('Putting right what a history says', () => {
  it('changes only what was said', async () => {
    const { said, history } = saidWith();
    await said.change(reader, 55, { finishedOn: null });
    await said.change(reader, 55, { stars: 3, counts: false });
    await said.change(reader, 55, { key: 'w1' });
    expect(history.correct.mock.calls).toEqual([
      [7, 55, { finishedOn: null }],
      [7, 55, { stars: 3, counts: false }],
      [7, 55, { workId: 1, maybeId: null, settled: true }],
    ]);
  });

  it('is only for the reader whose book it is, and with a book there is', async () => {
    const other = saidWith({ theirs: false });
    await expect(other.said.change(reader, 55, { stars: 1 })).rejects.toThrow('There is no such book');
    const { said, history } = saidWith();
    await expect(said.change(reader, 55, { key: 'w9' })).rejects.toThrow('There is no such book');
    expect(history.correct).not.toHaveBeenCalled();
  });
});

describe('All that a reader said, as their phone knows it', () => {
  const kept = (title: string, more: Parameters<typeof found>[0] | object = {}) => {
    const [{ past }] = booksOf([found({ title, author: title === 'Dune' ? 'Frank Herbert' : '', finished: true, ...more })]).values();
    return { past: { ...past, opened: true }, counts: true, sittings: [] };
  };
  const names = (books: { past: { title: string } }[]) => books.map(({ past }) => past.title);
  const always = () => true;

  it('has those that were only ticked as read, each once', async () => {
    const ticked = await saidWith({ there: true, kept: [kept('Emma')], marked: [1] }).said.all(reader);
    expect(names(ticked)).toEqual(['Dune', 'Emma']);
    const both = await saidWith({ there: true, kept: [kept('Dune', { stars: 5 })], marked: [1] }).said.all(reader);
    expect(both.map(({ past }) => past.stars)).toEqual([5]);
  });

  it('is replaced as a whole: a tick stays one, and one that is missing is taken back', async () => {
    const same = saidWith({ there: true, kept: [kept('Ulysses')], marked: [1] });
    await same.said.replace(reader, [kept('Dune'), kept('Emma', { stars: 4 })], always);
    const [to, books, gone] = same.history.save.mock.calls[0] as [object, { past: { title: string } }[], string[]];
    expect(to).toMatchObject({ id: 4, format: 'said' });
    expect(names(books)).toEqual(['Emma']);
    expect(gone).toEqual([kept('Ulysses').past.same]);
    expect(same.shelf.mark).not.toHaveBeenCalled();
    expect(same.history.use).not.toHaveBeenCalled();
    expect(same.history.link).toHaveBeenCalledWith([{ id: 56, workId: 3 }]);

    const without = saidWith({ marked: [1] });
    await without.said.replace(reader, [], always);
    expect(without.shelf.mark).toHaveBeenCalledWith(7, 1, null);
    expect(without.history.save).not.toHaveBeenCalled();
  });

  it('begins with the first book, and one with stars is more than a tick', async () => {
    const { said, history } = saidWith({ marked: [1] });
    await said.replace(reader, [kept('Dune', { stars: 5 })], always);
    expect(names((history.save.mock.calls[0] as [object, { past: { title: string } }[]])[1])).toEqual(['Dune']);
    expect(history.use).toHaveBeenCalledWith(4);
  });

  it('is left alone when it is no longer what the phone knew', async () => {
    const { said, history, shelf } = saidWith({ there: true, kept: [kept('Emma')], marked: [1] });
    await expect(said.replace(reader, [], (there) => there.length === 1)).rejects.toThrow('It was changed here meanwhile');
    expect(history.save).not.toHaveBeenCalled();
    expect(shelf.mark).not.toHaveBeenCalled();
  });

  it('has the stars that the reader gave it last, wherever that was', async () => {
    const said = (same: string) => ({ past: { same, stars: 4 }, counts: true, sittings: [] });
    const rated = [
      { workId: 1, stars: 2 },
      { workId: 2, stars: null },
    ];
    const { said: service } = saidWith({ there: true, kept: [said('dune'), said('emma'), said('persuasion')], rated });
    expect((await service.all(reader)).map(({ past }) => past.stars)).toEqual([2, null, 4]);
  });
});
