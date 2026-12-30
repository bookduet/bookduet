import type { RequestUser } from '../../common/types/request-user';
import { ReadingService } from './reading.service';

const NOW = Date.parse('2026-12-18T12:00:00Z');
const HOUR = 3_600_000;
const reader = { id: 7, settings: { dashboardConfig: { readingGoal: 40 } } } as unknown as RequestUser;
const work = (id: number, title: string, author: string, ...genres: string[]) => [id, { id, title, author, genres, cover: `cover${id}` }] as const;
const session = (bookId: number | null, from: string, hours: number, more: object = {}) => {
  const startedAt = Date.parse(from);
  return { bookId, heard: false, startedAt, endedAt: startedAt + hours * HOUR, seconds: hours * 3600, pages: null, ...more };
};
const attempt = (more: object) => ({ id: 1, bookId: null, on: '2026-12-01', stars: null, origin: 'automatic', title: null, authors: null, ...more });
const told = (more: object) => ({
  ...{ id: 90, source: 'kindle', same: 'emma jane austen', title: 'Emma', author: 'Jane Austen', genres: [], finished: true },
  ...{ finishedOn: '2025-05-03', stars: null, workId: null, ...more },
});

type There = Partial<
  Record<'sessions' | 'attempts' | 'ticked' | 'onPhone' | 'marked' | 'past' | 'pastSittings' | 'rated' | 'library', object[] | number[]>
>;

/** The reading of somebody over a database that has `there`. */
function readingWith(there: There, onShelf: object = {}) {
  const of = (name: keyof There) => vi.fn().mockResolvedValue(there[name] ?? []);
  const repository = {
    ...{ sessions: of('sessions'), attempts: of('attempts'), ticked: of('ticked'), onPhone: of('onPhone'), marked: of('marked') },
    ...{ past: of('past'), pastSittings: of('pastSittings'), rated: of('rated'), library: of('library') },
  };
  const works = new Map([work(1, 'Dune', 'Frank Herbert', 'science-fiction'), work(2, 'Emma', 'Jane Austen', 'fiction', 'classics')]);
  const service = new ReadingService(
    repository as never,
    { get: vi.fn().mockResolvedValue(works) } as never,
    { of: vi.fn().mockResolvedValue(new Map([[1, { bookId: 10, state: 'Read', ...onShelf }]])), owned: vi.fn().mockResolvedValue({}) } as never,
  );
  return { service, repository };
}
const inLibrary = (more: object) => ({ bookId: 10, title: 'Dune (my copy)', author: 'F. Herbert', isSeen: true, stars: null, workId: 1, ...more });

beforeEach(() => vi.useFakeTimers({ now: NOW, toFake: ['Date'] }));
afterEach(() => vi.useRealTimers());

describe('All that somebody read', () => {
  it('adds up what was read here, on the phone and before', async () => {
    const { service } = readingWith({
      sessions: [session(10, '2026-12-17T10:00:00Z', 2), session(10, '2026-12-18T10:00:00Z', 1, { heard: true })],
      library: [inLibrary({})],
      onPhone: [{ workId: 2, at: new Date('2026-11-02T10:00:00Z'), wasRead: true }],
      past: [told({ finishedOn: '2026-03-01', title: 'A rare one', same: 'a rare one', author: '', genres: ['Poetry'] })],
      pastSittings: [
        { past: 90, heard: false, startedAt: Date.parse('2026-02-01T10:00:00Z'), endedAt: Date.parse('2026-02-01T13:00:00Z'), millis: 3 * HOUR },
      ],
    });
    const stats = await service.stats(reader, 'year', 'UTC');
    expect(stats).toMatchObject({
      finished: 2,
      goal: 40,
      readMinutes: 300,
      heardMinutes: 60,
      streak: { now: 2 },
      sources: ['here', 'kindle', 'phone'],
    });
    expect(stats.genres).toEqual([
      { name: 'science-fiction', minutes: 180 },
      { name: 'poetry', minutes: 180 },
    ]);
    expect(await service.stats(reader, 'year', 'UTC', 'kindle')).toMatchObject({ finished: 1, readMinutes: 180, heardMinutes: 0 });
  });

  it('has no goal unless BookOrbit has one', async () => {
    const { service } = readingWith({});
    for (const settings of [undefined, {}, { dashboardConfig: { readingGoal: 'many' } }, { dashboardConfig: { readingGoal: 0 } }])
      expect(await service.stats({ ...reader, settings } as RequestUser, 'year', 'UTC')).not.toHaveProperty('goal');
  });

  it('tells of the week and the goal', async () => {
    const { service } = readingWith({ sessions: [session(10, '2026-12-17T10:00:00Z', 2)], library: [inLibrary({})] });
    expect(await service.week(reader, 'UTC')).toMatchObject({ minutes: 120, before: 0, finished: 0, goal: 40, year: 2026 });
  });

  it('counts a book once, whoever tells of it, and calls it what the library does', async () => {
    const { service } = readingWith({
      ticked: [{ bookId: 10, at: new Date('2026-12-10T10:00:00Z') }],
      library: [inLibrary({})],
      onPhone: [{ workId: 1, at: new Date('2026-12-11T10:00:00Z'), wasRead: false }],
      marked: [1],
      past: [told({ workId: 1, title: 'Dune: Deluxe', stars: 4 })],
      rated: [{ workId: 1, stars: 4.5 }],
    });
    const { books, count } = await service.finished(reader, 'UTC', {});
    expect(count).toBe(1);
    expect(books[0]).toEqual({
      ...{ title: 'Dune (my copy)', author: 'F. Herbert', key: 'w1', cover: 'cover1', bookId: 10 },
      // The day of a tick isn't the day it was read.
      ...{ source: 'kindle', on: '2025-05-03', stars: 4.5, past: 90, minutes: 0 },
      inHistory: { title: 'Dune: Deluxe', author: 'Jane Austen' },
    });
  });

  it('calls a book that was only read elsewhere what the library does', async () => {
    const elsewhere = [
      { onPhone: [{ workId: 1, at: new Date('2026-12-11T10:00:00Z'), wasRead: true }] },
      { past: [told({ workId: 1, title: 'Dune: Deluxe' })] },
      { marked: [1] },
    ];
    for (const there of elsewhere) {
      const { service } = readingWith(there, { title: 'Дюна', author: 'Фрэнк Герберт' });
      expect((await service.finished(reader, 'UTC', {})).books).toMatchObject([{ title: 'Дюна', author: 'Фрэнк Герберт' }]);
    }
  });

  it('says what a history calls a book, when that is something else', async () => {
    const past = [told({ workId: 1, title: 'Dune: Deluxe', author: 'Herbert' }), told({ id: 91 })];
    const { service } = readingWith({ past }, { title: 'Дюна' });
    const sameTitle = readingWith({ past }, { title: 'Dune: Deluxe', author: 'Somebody' }).service;
    expect((await sameTitle.finished(reader, 'UTC', {})).books[0].inHistory).toEqual({ title: 'Dune: Deluxe', author: 'Herbert' });
    const { books } = await service.finished(reader, 'UTC', {});
    expect(books.map(({ title, inHistory }) => [title, inHistory])).toEqual([
      ['Дюна', { title: 'Dune: Deluxe', author: 'Herbert' }],
      ['Emma', undefined],
    ]);
    expect((await service.finished(reader, 'UTC', { text: 'deluxe' })).count).toBe(1);
  });

  it('is added up once for all who ask at the same time, and anew for who asks later', async () => {
    const { service, repository } = readingWith({ sessions: [session(10, '2026-12-17T10:00:00Z', 2)], library: [inLibrary({})] });
    await Promise.all([service.signals(reader), service.signals(reader), service.signals({ ...reader, id: 8 })]);
    expect(repository.sessions.mock.calls).toEqual([[7], [8]]);
    await service.signals(reader);
    expect(repository.sessions).toHaveBeenCalledTimes(3);
    // Who has just changed something doesn't take what was begun before.
    await Promise.all([service.signals(reader), service.signals(reader, { afterChange: true })]);
    expect(repository.sessions).toHaveBeenCalledTimes(5);
  });

  it('is not shared with a key of the same reader that may see less', async () => {
    const { service, repository } = readingWith({});
    const key = { ...reader, permissions: [], credential: { kind: 'api_key', access: 'read', libraryIds: [3], ownerIsSuperuser: false } };
    await Promise.all([service.signals(reader), service.signals(key as unknown as RequestUser)]);
    expect(repository.sessions).toHaveBeenCalledTimes(2);
  });

  it('knows books that no site does, and those that are no longer there', async () => {
    const { service } = readingWith({
      attempts: [
        attempt({ id: 1, bookId: 11 }),
        attempt({ id: 2, title: 'Deleted', authors: '["One","Two"]', on: '2026-11-01', stars: 3 }),
        attempt({ id: 3, title: 'Broken', authors: 'not json', on: '2026-10-01' }),
        attempt({ id: 4, bookId: 12, on: '2026-09-01' }),
        attempt({ id: 5, bookId: 13, on: '2026-08-01' }),
      ],
      library: [
        inLibrary({ bookId: 11, workId: null, title: 'Our own recording', author: null, stars: 5 }),
        inLibrary({ bookId: 12, workId: null, title: 'Of another library', isSeen: false }),
      ],
    });
    const { books } = await service.finished(reader, 'UTC', {});
    expect(books.map(({ title, author, bookId, stars }) => [title, author, bookId, stars])).toEqual([
      ['Our own recording', '', 11, 5],
      ['Deleted', 'One, Two', undefined, 3],
      ['Broken', '', undefined, undefined],
      ['Of another library', 'F. Herbert', undefined, undefined],
      ['', '', undefined, undefined],
    ]);
  });

  it('says what the books tell of a taste, those that were never finished too', async () => {
    const { service } = readingWith({
      past: [told({}), told({ id: 91, same: 'dune', title: 'Dune', finished: false, finishedOn: null, stars: 2, workId: 1 })],
      rated: [{ workId: 2, stars: 5 }],
    });
    const signals = await service.signals(reader);
    expect(signals.map(({ title, key, finished, stars }) => [title, key, finished, stars])).toEqual([
      ['Dune', 'w1', false, 2],
      ['Emma', 'w2', false, 5],
      ['Emma', undefined, true, undefined],
    ]);
  });

  it('has no stars where the reader took them back, whatever a history says', async () => {
    const { service } = readingWith({
      past: [told({ id: 91, same: 'dune', title: 'Dune', stars: 4, workId: 1 })],
      rated: [
        { workId: 1, stars: null },
        { workId: 2, stars: null },
      ],
    });
    expect((await service.signals(reader)).map(({ key, stars }) => [key, stars])).toEqual([['w1', undefined]]);
    expect((await service.finished(reader, 'UTC', {})).books[0].stars).toBeUndefined();
  });
});
