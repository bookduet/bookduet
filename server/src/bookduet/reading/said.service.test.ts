import type { RequestUser } from '../../common/types/request-user';
import { SaidService } from './said.service';

const reader = { id: 7 } as RequestUser;
const dune = { id: 1, title: 'Dune', author: 'Frank Herbert' };

function saidWith({ there = false, known = true, historyOf = 4 as number | null } = {}) {
  const history = {
    all: vi.fn().mockResolvedValue(there ? [{ id: 4 }] : []),
    save: vi.fn().mockResolvedValue(4),
    use: vi.fn().mockResolvedValue(undefined),
    called: vi.fn().mockResolvedValue(55),
    link: vi.fn().mockResolvedValue(undefined),
    historyOf: vi.fn().mockResolvedValue(historyOf),
    change: vi.fn().mockResolvedValue(1),
  };
  const works = {
    get: vi.fn().mockImplementation(([id]: number[]) => Promise.resolve(new Map(id === 1 ? [[1, dune]] : []))),
    of: vi.fn().mockResolvedValue([known ? { id: 3 } : null]),
  };
  return { said: new SaidService(history as never, works as never), history };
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
    expect(history.change.mock.calls).toEqual([
      [4, { books: [55] }, { finishedOn: null }],
      [4, { books: [55] }, { stars: 3, counts: false }],
      [4, { books: [55] }, { workId: 1, maybeId: null, settled: true }],
    ]);
  });

  it('is only for the reader whose book it is, and with a book there is', async () => {
    const other = saidWith({ historyOf: null });
    await expect(other.said.change(reader, 55, { stars: 1 })).rejects.toThrow('There is no such book');
    const { said, history } = saidWith();
    await expect(said.change(reader, 55, { key: 'w9' })).rejects.toThrow('There is no such book');
    expect(history.change).not.toHaveBeenCalled();
  });
});
