import type { RequestUser } from '../../common/types/request-user';
import { SiteProblem } from '../info/info-source';
import { found, HistoryProblem } from './files/found';
import { HistoryService } from './history.service';
import { Turns } from './turns';
import { booksOf } from './past';

const { readApart } = vi.hoisted(() => ({ readApart: vi.fn() }));
vi.mock('./apart', () => ({ readApart }));

const reader = { id: 7 } as RequestUser;
const dune = found({ title: 'Dune', author: 'Frank Herbert', finished: true });
const emma = found({ title: 'Emma', author: 'Jane Austen' });
const pastOf = (book: typeof dune) => [...booksOf([book]).values()][0].past;
const row = (id: number, book: typeof dune, more: object = {}) => ({
  ...pastOf(book),
  id,
  counts: true,
  workId: null,
  maybeId: null,
  settled: false,
  ...more,
});
const work = (id: number, more: object = {}) => ({ id, title: `Work ${id}`, author: '', genres: [], cover: null, ...more });

function historyWith(more: Record<string, unknown> = {}, { token, works = {} }: { token?: string; works?: Record<string, unknown> } = {}) {
  const history = { id: 4, format: 'kindle', name: 'Kindle.zip', at: 0, isDone: false, isFromPhone: false, books: 2, counting: 1, buys: true };
  const answers = {
    ...{ all: [history], groups: [], kept: [], save: 4, unlinked: [], unknown: [], link: undefined, change: 1, use: undefined, remove: undefined },
    ...{ digests: [{ id: 4, format: 'kindle', digest: 'now' }], linkByName: undefined },
    ...{ outcome: { finished: 1 }, unsure: [], counting: [1], page: { rows: [], count: 0 }, forgetDeleted: undefined, ...more },
  };
  const fake = (all: object) => Object.fromEntries(Object.entries(all).map(([name, answer]) => [name, vi.fn().mockResolvedValue(answer)]));
  const repository = fake(answers);
  const known = fake({ of: [], match: [], ...works });
  known.get = vi
    .fn()
    .mockImplementation((ids: number[]) => Promise.resolve(new Map(ids.filter((id) => id > 0 && id < 9).map((id) => [id, work(id)]))));
  const json = vi.fn();
  const info = { usedBy: vi.fn().mockResolvedValue([]), siteFor: vi.fn().mockReturnValue({ json, token }) };
  const advice = { later: vi.fn() };
  const shown = {
    of: vi.fn().mockImplementation((_user: unknown, all: { id: number }[]) => Promise.resolve(all.map(({ id }) => ({ key: `w${id}` })))),
  };
  const shelf = { of: vi.fn().mockResolvedValue(new Map([[1, { bookId: 10 }]])) };
  const service = new HistoryService(
    repository as never,
    known as never,
    info as never,
    advice as never,
    shelf as never,
    shown as never,
    new Turns(),
  );
  return { service, repository, works: known, info, advice, json };
}

describe('Bringing a file', () => {
  const inFile = (...books: (typeof dune)[]) => readApart.mockResolvedValue({ histories: [{ format: 'kindle', buys: true, books }] });
  const bring = (service: HistoryService) => service.bringFile(reader, '/at', 'Kindle.zip', '/folder');

  it('begins a history and finds out which books they are', async () => {
    inFile(dune, emma);
    const rows = [row(1, dune), row(2, emma), row(3, found({ title: 'Unheard of', author: '' }))];
    const { service, repository } = historyWith(
      { all: [], unlinked: rows, unknown: [rows[2]] },
      { works: { of: [work(1), work(2, { genres: ['children'] }), null], match: [[{ work: work(5) }]] } },
    );
    expect(await bring(service)).toEqual({ histories: [4] });
    const [to, kept] = repository.save.mock.calls[0] as [object, { counts: boolean }[]];
    expect(to).toEqual({ userId: 7, format: 'kindle', buys: true, name: 'Kindle.zip' });
    // One that was never opened doesn't count until the reader says so.
    expect(kept.map(({ counts }) => counts)).toEqual([true, false]);
    expect(repository.link.mock.calls).toEqual([
      [
        [
          { id: 1, workId: 1 },
          { id: 2, workId: 2 },
          { id: 3, workId: undefined },
        ],
      ],
      [[{ id: 3, maybeId: 5 }]],
    ]);
    expect(repository.change).toHaveBeenCalledWith(4, { books: [2] }, { forChildren: true, counts: false });
  });

  it('brings the same history up to date, and leaves another alone', async () => {
    inFile(dune, emma);
    const same = historyWith({ kept: [{ past: pastOf(dune), counts: false, sittings: [] }] });
    await bring(same.service);
    expect(same.repository.save.mock.calls[0][0]).toMatchObject({ id: 4 });
    expect((same.repository.save.mock.calls[0][1] as { counts: boolean }[])[0].counts).toBe(false);

    const other = historyWith({ kept: [{ past: pastOf(found({ title: 'Of somebody else', author: '' })), counts: true, sittings: [] }] });
    await bring(other.service);
    expect(other.repository.save.mock.calls[0][0]).not.toHaveProperty('id');
  });

  it('gives a table that nobody knows back to be explained', async () => {
    readApart.mockResolvedValue({ table: { columns: ['a'] } });
    const { service, repository } = historyWith();
    expect(await bring(service)).toEqual({ table: { columns: ['a'] } });
    expect(repository.save).not.toHaveBeenCalled();
  });

  it('says what is wrong with it, and hides nothing that is wrong with us', async () => {
    const { service } = historyWith();
    inFile();
    await expect(bring(service)).rejects.toMatchObject({ response: { errorCode: 'empty' } });
    readApart.mockRejectedValue(new HistoryProblem('damaged'));
    await expect(bring(service)).rejects.toMatchObject({ response: { errorCode: 'damaged' } });
    readApart.mockRejectedValue(new Error('ours'));
    await expect(bring(service)).rejects.toThrow('ours');
  });

  it('takes one file after the other of the same reader', async () => {
    inFile(dune);
    const { service, repository } = historyWith({ all: [] });
    const order: string[] = [];
    repository.save.mockImplementation(async () => {
      order.push('begins');
      await new Promise((done) => setTimeout(done, 5));
      order.push('ends');
      return 4;
    });
    await Promise.all([bring(service), bring(service)]);
    expect(order).toEqual(['begins', 'ends', 'begins', 'ends']);
  });
});

describe('Bringing an account', () => {
  it('finds a public profile and takes its books', async () => {
    const { service, json, repository } = historyWith({ all: [] });
    json.mockResolvedValueOnce({ user_id: 77 }).mockResolvedValueOnce({ login: 'Reader', markcount: 2 });
    expect(await service.findProfile(reader, 'fantlab', 'reader')).toEqual({ id: '77', name: 'Reader', books: 2 });
    json.mockResolvedValueOnce({ items: [{ work_name: 'Дюна', work_author: 'Фрэнк Герберт', mark: 9 }] });
    expect(await service.bringAccount(reader, 'fantlab', { id: '77', name: 'Reader' })).toEqual({ histories: [4] });
    expect(repository.save.mock.calls[0][0]).toEqual({ userId: 7, format: 'fantlab', buys: false, name: 'Reader' });
  });

  it('says when there is nobody, no such site, no key, or no answer', async () => {
    const { service, json, info } = historyWith();
    json.mockResolvedValue(null);
    await expect(service.findProfile(reader, 'fantlab', 'nobody')).rejects.toThrow('Nobody has this name there');
    await expect(service.bringAccount(reader, 'fantlab', { name: 'x' })).rejects.toThrow('No such profile');
    await expect(service.findProfile(reader, 'elsewhere', 'x')).rejects.toThrow('No such site');
    await expect(service.bringAccount(reader, 'hardcover', { name: 'x' })).rejects.toMatchObject({ response: { errorCode: 'wrong-key' } });
    json.mockRejectedValue(new SiteProblem('refused', 'no'));
    await expect(service.findProfile(reader, 'fantlab', 'x')).rejects.toMatchObject({ response: { errorCode: 'wrong-key' } });
    json.mockRejectedValue(new SiteProblem('broken', 'no'));
    await expect(service.findProfile(reader, 'fantlab', 'x')).rejects.toMatchObject({ response: { errorCode: 'unreachable' } });
    info.siteFor.mockReturnValue(null);
    await expect(service.findProfile(reader, 'fantlab', 'x')).rejects.toThrow('No such site');
  });
});

describe('A history that is here', () => {
  it('is nobody else’s to see or change', async () => {
    const { service, repository } = historyWith({ all: [] });
    const wish = { order: 'date', skip: 0 } as const;
    const asked = [
      ...[() => service.details(reader, 4), () => service.books(reader, 4, wish), () => service.count(reader, 4, { counts: true })],
      ...[() => service.use(reader, 4), () => service.outcome(reader, 4), () => service.unsure(reader, 4)],
      ...[() => service.settle(reader, 4, 1, null), () => service.remove(reader, 4)],
    ];
    for (const ask of asked) await expect(ask()).rejects.toThrow('There is no such history');
    for (const name of ['page', 'change', 'use', 'remove']) expect(repository[name]).not.toHaveBeenCalled();
    expect(await service.all(reader)).toEqual([]);
  });

  it('shows its groups and its books, with those of the library', async () => {
    const rows = [
      { ...row(1, dune, { workId: 1, stars: 5, finishedOn: '2025-05-03' }), group: 'Read', minutes: 540 },
      { ...row(2, emma), group: 'Unopened', minutes: null },
    ];
    const { service } = historyWith({ page: { rows, count: 2 }, groups: [{ group: 'Read', books: 1, counting: 1 }] });
    expect(await service.details(reader, 4)).toMatchObject({ id: 4, groups: [{ group: 'Read' }] });
    const { books, count } = await service.books(reader, 4, { order: 'date', skip: 0 });
    expect(count).toBe(2);
    expect(books).toEqual([
      expect.objectContaining({
        id: 1,
        title: 'Dune',
        group: 'Read',
        counts: true,
        isFinished: true,
        finishedOn: '2025-05-03',
        stars: 5,
        minutes: 540,
        bookId: 10,
      }),
      expect.objectContaining({ id: 2, title: 'Emma', isFinished: false, finishedOn: undefined, minutes: undefined, bookId: undefined }),
    ]);
  });

  it('counts from when the reader says so, and then its books are asked about', async () => {
    const { service, repository, advice } = historyWith();
    await service.count(reader, 4, { group: 'Read', counts: false });
    expect(repository.change).toHaveBeenCalledWith(4, { group: 'Read' }, { counts: false });
    await service.use(reader, 4);
    expect(repository.use).toHaveBeenCalledWith(4);
    expect(advice.later).toHaveBeenCalledWith([work(1)], []);
    expect(await service.outcome(reader, 4)).toMatchObject({ id: 4, finished: 1 });
    await service.remove(reader, 4);
    expect(repository.remove).toHaveBeenCalledWith(4);
    await service.forgetDeleted();
    expect(repository.forgetDeleted).toHaveBeenCalled();
  });

  it('asks which book it is only when there is one it may be', async () => {
    const { service } = historyWith({ unsure: [row(1, dune, { maybeId: 5, finishedOn: '2025-05-03' }), row(2, emma, { maybeId: 99 })] });
    expect(await service.unsure(reader, 4)).toEqual([
      { id: 1, title: 'Dune', author: 'Frank Herbert', finishedOn: '2025-05-03', maybe: { key: 'w5' } },
    ]);
  });

  it('takes which book it is, or that nobody knows', async () => {
    const { service, repository } = historyWith();
    await service.settle(reader, 4, 1, 'w5');
    await service.settle(reader, 4, 2, null);
    expect(repository.change.mock.calls).toEqual([
      [4, { books: [1] }, { settled: true, maybeId: null, workId: 5 }],
      [4, { books: [2] }, { settled: true, maybeId: null }],
    ]);
    await expect(service.settle(reader, 4, 1, 'w99')).rejects.toThrow('There is no such book');
    repository.change.mockResolvedValue(0);
    await expect(service.settle(reader, 4, 3, null)).rejects.toThrow('There is no such book in it');
  });
});

describe('A history that a phone has', () => {
  const kept = (book: typeof dune, more: object = {}) => ({ past: pastOf(book), counts: true, sittings: [], ...more });
  const from = { format: 'goodreads', name: 'books.csv', buys: false };

  it('begins as the phone has it, and nothing is left out by a guess', async () => {
    const rows = [row(1, dune), row(2, emma)];
    const { service, repository, advice } = historyWith({ unlinked: rows }, { works: { of: [work(1), work(2, { genres: ['children'] })] } });
    expect(await service.take(reader, from, [kept(dune, { workId: 1 }), kept(emma)])).toEqual({ id: 4, digest: 'now' });
    const [to, books, gone] = repository.save.mock.calls[0] as [object, object[], string[]];
    expect(to).toEqual({ userId: 7, ...from, fromPhone: true });
    expect(books).toHaveLength(2);
    expect(gone).toEqual([]);
    expect(repository.linkByName).toHaveBeenCalledWith(4, [{ same: pastOf(dune).same, workId: 1 }]);
    expect(repository.change).not.toHaveBeenCalled();
    expect(repository.use).toHaveBeenCalledWith(4);
    expect(advice.later).toHaveBeenCalled();
  });

  it('takes the place of what is here, under the name it has here', async () => {
    const { service, repository } = historyWith({ kept: [kept(dune), kept(emma)] });
    await service.take(reader, { ...from, id: 4, based: 'now' }, [kept(dune)]);
    expect(repository.save).toHaveBeenCalledWith(
      { id: 4, userId: 7, format: 'kindle', name: 'Kindle.zip', buys: true },
      [expect.objectContaining({ counts: true })],
      [pastOf(emma).same],
    );
    expect(repository.use).not.toHaveBeenCalled();
  });

  it('is refused when it was changed here, or is no longer here', async () => {
    const { service, repository } = historyWith();
    await expect(service.take(reader, { ...from, id: 4, based: 'before' }, [])).rejects.toThrow('It was changed here meanwhile');
    repository.digests.mockResolvedValue([]);
    await expect(service.take(reader, { ...from, id: 4, based: 'now' }, [])).rejects.toThrow('There is no such history');
    repository.all.mockResolvedValue([]);
    await expect(service.take(reader, { ...from, id: 4, based: 'now' }, [])).rejects.toThrow('There is no such history');
    expect(repository.save).not.toHaveBeenCalled();
  });

  it('is given whole', async () => {
    const { service } = historyWith({ kept: [kept(dune, { settledAs: 5 })] });
    expect(await service.digests(reader)).toEqual([{ id: 4, format: 'kindle', digest: 'now' }]);
    expect(await service.whole(reader, 4)).toMatchObject({ history: { id: 4, buys: true }, digest: 'now', books: [{ settledAs: 5 }] });
  });
});
