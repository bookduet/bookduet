import type { RequestUser } from '../../common/types/request-user';
import type { Signal } from '../reading/reading';
import { OpinionsService } from './opinions.service';

const reader = { id: 7 } as RequestUser;
const work = (id: number) => ({ id, title: `Work ${id}`, author: '' });
const signal = (id: number, stars?: number): Partial<Signal> => ({ key: `w${id}`, title: `Work ${id}`, author: '', stars });

/** Works 1 to 8 are known, and those under 5 are in the library. */
function opinionsWith({ signals = [] as Partial<Signal>[], out = [] as number[], past = undefined as number | undefined } = {}) {
  const repository = { out: vi.fn().mockResolvedValue(out), bringBack: vi.fn() };
  const history = { ofWork: vi.fn().mockResolvedValue(past), correct: vi.fn().mockResolvedValue(true) };
  const said = { add: vi.fn() };
  const shelf = {
    mark: vi.fn(),
    of: vi.fn((_: unknown, ids: number[]) => Promise.resolve(new Map(ids.filter((id) => id < 5).map((id) => [id, { bookId: id * 10 }])))),
  };
  const works = {
    get: vi.fn((ids: number[]) => Promise.resolve(new Map(ids.filter((id) => id > 0 && id < 9).map((id) => [id, work(id)])))),
    of: vi.fn().mockResolvedValue([work(1), null]),
  };
  const books = { bulkSetRating: vi.fn() };
  const service = new OpinionsService(
    ...([repository, history, { signals: vi.fn().mockResolvedValue(signals) }, said, shelf, works, books] as never as ConstructorParameters<
      typeof OpinionsService
    >),
  );
  return { service, repository, history, said, shelf, books };
}

describe('What a reader thinks of books', () => {
  it('is their stars, and what is not for them', async () => {
    const { service } = opinionsWith({ signals: [signal(2, 4), signal(3), signal(1, 2), { title: 'Unknown', stars: 5 }], out: [1, 6] });
    expect(await service.of(reader, [{ title: 'Work 1' }, { title: 'x' }] as never)).toEqual({
      books: [
        { ...work(1), id: undefined, key: 'w1', stars: 2, isOut: true },
        { ...work(2), id: undefined, key: 'w2', stars: 4, isOut: false },
        { ...work(6), id: undefined, key: 'w6', isOut: true },
      ],
      keys: ['w1', null],
    });
  });

  it('has another digest when one of them changes', async () => {
    const digest = (signals: Partial<Signal>[], out: number[] = []) => opinionsWith({ signals, out }).service.digest(reader);
    expect(await digest([signal(1, 2), signal(2, 3)])).toBe(await digest([signal(2, 3), signal(1, 2)]));
    expect(await digest([signal(1, 3)])).not.toBe(await digest([signal(1, 2)]));
    expect(await digest([signal(1, 2)], [1])).not.toBe(await digest([signal(1, 2)]));
  });
});

describe('What a phone says of books', () => {
  it('goes to the library for its books, and to a history for the others', async () => {
    const { service, books, said, history } = opinionsWith();
    const wanted = [1, 2, 6].map((id) => ({ key: `w${id}`, stars: 4, isOut: false }));
    await service.keep(reader, [...wanted, { key: 'w99', stars: 1, isOut: true }]);
    expect(books.bulkSetRating.mock.calls).toEqual([[[10, 20], 4, reader]]);
    expect(said.add.mock.calls).toEqual([[reader, { key: 'w6', stars: 4 }]]);
    expect(history.correct).not.toHaveBeenCalled();
  });

  it('puts right the history that a book is in', async () => {
    const { service, said, history } = opinionsWith({ past: 55 });
    await service.keep(reader, [{ key: 'w6', stars: 4, isOut: false }]);
    expect(history.correct).toHaveBeenCalledWith(7, 55, { stars: 4 });
    expect(said.add).not.toHaveBeenCalled();
  });

  it('takes stars away wherever they are', async () => {
    const { service, books, said, history } = opinionsWith({ signals: [signal(1, 4), signal(6, 4)], past: 55 });
    await service.keep(
      reader,
      [1, 6].map((id) => ({ key: `w${id}`, isOut: false })),
    );
    expect(books.bulkSetRating.mock.calls).toEqual([[[10], null, reader]]);
    expect(history.correct.mock.calls).toEqual([
      [7, 55, { stars: null }],
      [7, 55, { stars: null }],
    ]);
    expect(said.add).not.toHaveBeenCalled();
  });

  it('marks what is not for them, takes that back, and touches nothing that is so already', async () => {
    const { service, shelf, repository, books } = opinionsWith({ signals: [signal(3, 4)], out: [2, 3] });
    const kept = await service.keep(reader, [
      { key: 'w1', isOut: true },
      { key: 'w2', isOut: false },
      { key: 'w3', isOut: true, stars: 4 },
    ]);
    expect(shelf.mark.mock.calls).toEqual([[7, 1, 'Never']]);
    expect(repository.bringBack.mock.calls).toEqual([[7, 2]]);
    expect(books.bulkSetRating).not.toHaveBeenCalled();
    // As the server has it now, which is what the phone goes on from.
    expect(kept.books.map(({ key, isOut }) => [key, isOut])).toEqual([
      ['w1', false],
      ['w2', true],
      ['w3', true],
    ]);
  });
});
