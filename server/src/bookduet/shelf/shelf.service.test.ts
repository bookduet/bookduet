import type { RequestUser } from '../../common/types/request-user';
import type { Counted } from '../score/order';
import { ShelfService } from './shelf.service';

const reader = { id: 7, contentFilters: [] } as unknown as RequestUser;
const SITES: Counted[] = [{ source: 'one', country: '' }];
const MINUTE = 60_000;

/** A shelf over a database that answers with `there`. */
function shelfWith(there: { copies?: object[]; marks?: object[]; finished?: number[]; scored?: { minutesAgo: number; counted: Counted[] } | null }) {
  const { copies = [], marks = [], finished = [], scored = null } = there;
  const repository = {
    copies: vi.fn().mockResolvedValue(copies),
    marks: vi.fn().mockResolvedValue(marks),
    finished: vi.fn().mockResolvedValue(new Set(finished)),
    mark: vi.fn().mockResolvedValue(undefined),
    worksOf: vi.fn().mockResolvedValue(new Map([[1, 2]])),
    scored: vi.fn().mockResolvedValue(scored && { at: new Date(Date.now() - scored.minutesAgo * MINUTE), counted: JSON.stringify(scored.counted) }),
    score: vi.fn().mockResolvedValue(undefined),
    forgetDeleted: vi.fn().mockResolvedValue(undefined),
  };
  const scope = { visibleIdsOrAll: vi.fn().mockResolvedValue([3]) };
  return { shelf: new ShelfService(repository as never, scope as never), repository };
}

describe('What is on the shelf', () => {
  const stateOf = async (status: string | null, finished: number[] = []) => {
    const { shelf } = shelfWith({ copies: [{ workId: 1, bookId: 10, status }], finished });
    return (await shelf.of(reader, [1])).get(1);
  };

  it('says how far the reader is with their book', async () => {
    expect(await stateOf(null)).toEqual({ bookId: 10, state: 'Yours' });
    expect(await stateOf('want_to_read')).toEqual({ bookId: 10, state: 'Yours' });
    expect(await stateOf('on_hold')).toEqual({ bookId: 10, state: 'Reading' });
    expect(await stateOf('skimmed')).toEqual({ bookId: 10, state: 'Read' });
    // Finished on the phone.
    expect(await stateOf('reading', [1])).toEqual({ bookId: 10, state: 'Read' });
  });

  it('calls a book what the library calls it', async () => {
    const copies = [
      { workId: 1, bookId: 10, status: null, title: 'Жизнь Пи', author: 'Янн Мартел' },
      { workId: 2, bookId: 11, status: null, title: 'Emma', author: null },
    ];
    const shelf = await shelfWith({ copies }).shelf.of(reader, [1, 2]);
    expect(shelf.get(1)).toEqual({ bookId: 10, state: 'Yours', title: 'Жизнь Пи', author: 'Янн Мартел' });
    expect(shelf.get(2)).toEqual({ bookId: 11, state: 'Yours', title: 'Emma' });
  });

  it('takes the copy that was read, of several', async () => {
    const copy = (bookId: number, status: string | null) => ({ workId: 1, bookId, status });
    const { shelf } = shelfWith({ copies: [copy(10, null), copy(11, 'read'), copy(12, 'reading')] });
    expect((await shelf.of(reader, [1])).get(1)).toEqual({ bookId: 11, state: 'Read' });
  });

  it('has what was said of books that are not in the library', async () => {
    const { shelf } = shelfWith({
      copies: [{ workId: 1, bookId: 10, status: null }],
      marks: [
        { workId: 1, mark: 'Never' },
        { workId: 2, mark: 'Want' },
        { workId: 3, mark: 'Read' },
      ],
      finished: [4],
    });
    expect(Object.fromEntries(await shelf.of(reader, [1, 2, 3, 4, 5]))).toEqual({
      1: { bookId: 10, state: 'Yours', mark: 'Never' },
      2: { mark: 'Want' },
      3: { state: 'Read', mark: 'Read' },
      4: { state: 'Read' },
    });
  });

  it('looks only in the libraries that the reader may see', async () => {
    const { shelf, repository } = shelfWith({});
    expect(await shelf.worksOf(reader, [1])).toEqual(new Map([[1, 2]]));
    expect(repository.worksOf).toHaveBeenCalledWith({ libraryIds: [3], contentFilters: [] }, [1]);
    await shelf.mark(7, 2, 'Want');
    expect(repository.mark).toHaveBeenCalledWith(7, [2], 'Want');
    await shelf.mark(7, [2, 3], 'Never');
    expect(repository.mark).toHaveBeenCalledWith(7, [2, 3], 'Never');
    await shelf.forgetDeleted();
    expect(repository.forgetDeleted).toHaveBeenCalledOnce();
  });
});

describe('The scores of a library', () => {
  it('are waited for only when there are none, or other sites count now', async () => {
    for (const scored of [null, { minutesAgo: 1, counted: [] }]) {
      const { shelf, repository } = shelfWith({ scored });
      let isMade = false;
      repository.score.mockImplementation(async () => {
        await Promise.resolve();
        isMade = true;
      });
      await shelf.score(7, SITES);
      expect(isMade).toBe(true);
    }
  });

  it('stay for ten minutes, and are then made while the old ones are shown', async () => {
    const fresh = shelfWith({ scored: { minutesAgo: 9, counted: SITES } });
    await fresh.shelf.score(7, SITES);
    expect(fresh.repository.score).not.toHaveBeenCalled();
    const old = shelfWith({ scored: { minutesAgo: 11, counted: SITES } });
    old.repository.score.mockReturnValue(new Promise(() => undefined));
    await old.shelf.score(7, SITES);
    expect(old.repository.score).toHaveBeenCalledOnce();
  });

  it('stay when making them fails', async () => {
    const { shelf, repository } = shelfWith({ scored: { minutesAgo: 11, counted: SITES } });
    repository.score.mockRejectedValue(new Error('the database is away'));
    await expect(shelf.score(7, SITES)).resolves.toBeUndefined();
  });

  it('are made once for all who wait for the same', async () => {
    const { shelf, repository } = shelfWith({});
    await Promise.all([shelf.score(7, SITES), shelf.score(7, SITES)]);
    expect(repository.score).toHaveBeenCalledOnce();
    await shelf.score(7, SITES);
    expect(repository.score).toHaveBeenCalledTimes(2);
  });

  it('are made ahead every hour for who does not look at them', async () => {
    const recent = shelfWith({ scored: { minutesAgo: 50, counted: SITES } });
    await recent.shelf.scoreAhead(7, SITES);
    expect(recent.repository.score).not.toHaveBeenCalled();
    const old = shelfWith({ scored: { minutesAgo: 61, counted: SITES } });
    await old.shelf.scoreAhead(7, SITES);
    expect(old.repository.score).toHaveBeenCalledOnce();
  });
});
