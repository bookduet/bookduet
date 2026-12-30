import { randomUUID } from 'node:crypto';
import { sql } from 'drizzle-orm';

import { EMPTY_CONTENT_FILTER_RULES, type CameHistory, type MyReading, type ReadBook, type ReadBooks, type UnsureBook } from '@bookorbit/types';
import { marks, places, works } from '../../src/bookduet/db/schema';
import { InfoRepository } from '../../src/bookduet/info/info.repository';
import { LinksService } from '../../src/bookduet/library/links.service';
import { ReadingRepository } from '../../src/bookduet/reading/reading.repository';
import { ShelfService } from '../../src/bookduet/shelf/shelf.service';
import { WorksService } from '../../src/bookduet/works/works.service';
import type { RequestUser } from '../../src/common/types/request-user';
import {
  authors,
  bookAuthors,
  bookMetadata,
  books,
  libraries,
  readingAttempts,
  readingSessions,
  userBookRatings,
  userBookStatus,
  users,
} from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, sendFile, type World } from './world';

// What the pages W11 and W12 ask.

const DAY = 86_400_000;
const HOUR = 3_600_000;
const today = new Date(new Date().setUTCHours(12, 0, 0, 0)).getTime() - DAY;
const dayOf = (at: number) => new Date(at).toISOString().slice(0, 10);

const GOODREADS = [
  'Title,Author,ISBN,ISBN13,My Rating,Date Read,Bookshelves,Exclusive Shelf',
  'Nine Princes in Amber,Roger Zelazny,,,4,2020/05/03,,read',
  'The Guns of Avalon,Roger Zelazny,,,5,2019/05/03,,read',
  'A Book of Nobody,No One,,,0,,,read',
].join('\n');

describe('What somebody read', () => {
  let world: World;
  let reader: { id: number; token: string };
  const inLibrary = new Map<string, number>();

  const get = async <T>(path: string, token = reader.token) => {
    const { status, body } = await world.ask('GET', `reading/${path}`, undefined, token);
    expect(status).toBe(200);
    return body as T;
  };
  const stats = (span: string, more = '') => get<MyReading>(`stats?zone=UTC&span=${span}${more}`);
  const finished = async (more = '') => get<ReadBooks>(`finished?zone=UTC${more}`);
  const rows = async (more = '') => (await finished(more)).books.map(({ title, source, on }) => [title, source, on]);
  const one = async (title: string): Promise<ReadBook> => (await finished()).books.find((book) => book.title === title)!;
  const add = (book: object) => world.ask('POST', 'reading/finished', book, reader.token);
  const change = (past: number, what: object, token = reader.token) => world.ask('PUT', `reading/finished/${past}`, what, token);
  const newcomer = async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    return { token: accessToken, id: userId };
  };
  const bring = async () => {
    const { body } = await sendFile(world, 'history/files', 'goodreads.csv', GOODREADS, reader.token);
    const [id] = (body as { histories: number[] } & CameHistory).histories;
    expect((await world.ask('POST', `history/${id}/use`, undefined, reader.token)).status).toBe(204);
    return id;
  };
  const read = async (title: string, at: number, hours: number, type = 'read', progressDelta: number | null = null) => {
    const bookId = inLibrary.get(title)!;
    const [startedAt, endedAt] = [new Date(at), new Date(at + hours * HOUR)];
    const session = {
      userId: reader.id,
      bookId,
      sessionId: randomUUID(),
      sessionType: type,
      startedAt,
      endedAt,
      durationSeconds: hours * 3600,
      progressDelta,
    };
    await world.db.insert(readingSessions).values(session);
  };
  const attempt = (title: string, endedOn: string, origin: 'manual' | 'bookorbit' = 'bookorbit') =>
    world.db.insert(readingAttempts).values({ userId: reader.id, bookId: inLibrary.get(title), endedOn, outcome: 'completed', origin });

  beforeAll(async () => {
    world = await createWorld({ multipart: true });
    const folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    const [by] = await world.db.insert(authors).values({ name: 'Roger Zelazny' }).returning();
    for (const title of ['Nine Princes in Amber', 'Sign of the Unicorn', '...']) {
      const [book] = await world.db
        .insert(books)
        .values({ ...folder, folderPath: randomUUID(), status: 'present' })
        .returning();
      await world.db.insert(bookMetadata).values({ bookId: book.id, title, pageCount: 200 });
      await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
      inLibrary.set(title, book.id);
    }
    await world.app.get(LinksService, { strict: false }).everyMinute();
  }, 60_000);

  beforeEach(async () => {
    reader = await newcomer();
    await world.db
      .update(users)
      .set({ isSuperuser: true })
      .where(sql`id = ${reader.id}`);
  });
  afterAll(async () => {
    await world.db.delete(libraries);
    await world.close();
  });

  it('is nothing at first', async () => {
    expect(await stats('year')).toMatchObject({ finished: 0, readMinutes: 0, heardMinutes: 0, streak: { now: 0, best: 0 }, best: [], sources: [] });
    expect(await finished()).toEqual({ books: [], count: 0, months: [], years: [], sources: [] });
  });

  it('is what was read here and what a history says', async () => {
    await read('Sign of the Unicorn', today, 2, 'read', 50);
    await read('Sign of the Unicorn', today - DAY, 1, 'listen', 25);
    await attempt('Sign of the Unicorn', dayOf(today));
    await world.db.insert(userBookRatings).values({ userId: reader.id, bookId: inLibrary.get('Sign of the Unicorn')!, rating: 5, ratingExact: 4.5 });
    await bring();
    const all = await stats('all');
    expect(all).toMatchObject({ finished: 4, readMinutes: 120, heardMinutes: 60, pagesAnHour: 50, streak: { now: 2, best: 2 } });
    expect(all.bars[0]).toMatchObject({ on: '2019-01-01', finished: { goodreads: 1 } });
    expect(all.authors[0]).toMatchObject({ name: 'Roger Zelazny', books: 3 });
    expect(all.best.map(({ title, stars }) => [title, stars])).toEqual([
      ['The Guns of Avalon', 5],
      ['Sign of the Unicorn', 4.5],
      ['Nine Princes in Amber', 4],
    ]);
    expect(all.sources).toEqual(['goodreads', 'here']);
    expect(await stats('all', '&source=goodreads')).toMatchObject({ finished: 3, readMinutes: 0 });
    expect(await rows()).toEqual([
      ['Sign of the Unicorn', 'here', dayOf(today)],
      ['Nine Princes in Amber', 'goodreads', '2020-05-03'],
      ['The Guns of Avalon', 'goodreads', '2019-05-03'],
      ['A Book of Nobody', 'goodreads', undefined],
    ]);
    const { books: list } = await finished();
    expect(list[0]).toMatchObject({ minutes: 180, stars: 4.5, bookId: inLibrary.get('Sign of the Unicorn') });
    // The history's book is in the library too.
    expect(list[1]).toMatchObject({ stars: 4, bookId: inLibrary.get('Nine Princes in Amber'), key: expect.stringMatching(/^w\d+$/) });
    expect(list[2].bookId).toBeUndefined();
    expect(await rows('&year=2019')).toHaveLength(1);
    expect(await rows(`&text=${encodeURIComponent('zelazny guns')}`)).toHaveLength(1);
    expect(await rows('&source=here')).toHaveLength(1);
  });

  it('counts a history only when the reader said so', async () => {
    await sendFile(world, 'history/files', 'goodreads.csv', GOODREADS, reader.token);
    expect((await finished()).count).toBe(0);
  });

  it('goes by the day of a history when a book was only ticked here', async () => {
    await attempt('Nine Princes in Amber', dayOf(today), 'manual');
    expect(await rows()).toEqual([['Nine Princes in Amber', 'here', dayOf(today)]]);
    await bring();
    expect((await rows())[0]).toEqual(['Nine Princes in Amber', 'goodreads', '2020-05-03']);
    await read('Nine Princes in Amber', today, 1);
    expect((await rows())[0]).toEqual(['Nine Princes in Amber', 'here', dayOf(today)]);
  });

  it('knows a status without a read, a mark, the phone and a book that was deleted', async () => {
    const at = new Date(today);
    await world.db
      .insert(userBookStatus)
      .values({ userId: reader.id, bookId: inLibrary.get('...')!, status: 'read', source: 'manual', finishedAt: at });
    const [gone, marked, phone] = await world.db
      .insert(works)
      .values(['Gone', 'Marked', 'On the Phone'].map((title) => ({ title, author: 'Somebody' })))
      .returning();
    await world.db.insert(marks).values({ userId: reader.id, workId: marked.id, mark: 'Read' });
    const place = { userId: reader.id, workId: phone.id, device: 'phone', name: 'Phone', seenAt: at };
    await world.db.insert(places).values([
      { ...place, kind: 'finished', fraction: 1 },
      { ...place, kind: 'text', fraction: 0.99 },
    ]);
    await world.db.insert(readingAttempts).values({
      ...{ userId: reader.id, endedOn: '2021-02-03', outcome: 'completed', origin: 'bookorbit' },
      ...{ bookTitleSnapshot: gone.title, bookAuthorsSnapshot: '["One, A.","Two"]' },
    });
    const { books: list } = await finished();
    expect(list.map(({ title, source, on }) => [title, source, on]).sort()).toEqual([
      ['...', 'here', dayOf(today)],
      ['Gone', 'here', '2021-02-03'],
      ['Marked', 'here', undefined],
      ['On the Phone', 'phone', dayOf(today)],
    ]);
    expect((await one('Gone')).author).toBe('One, A., Two');
  });

  it('takes a book that was read elsewhere', async () => {
    expect((await add({ title: 'The Hand of Oberon', author: 'Roger Zelazny', finishedOn: '2018-02-03', stars: 4 })).status).toBe(204);
    expect(await one('The Hand of Oberon')).toMatchObject({ source: 'said', on: '2018-02-03', stars: 4, past: expect.any(Number) });
    // Once more, with another day.
    await add({ title: 'The Hand of Oberon', author: 'Roger Zelazny', finishedOn: '2017-02-03' });
    expect(await rows()).toEqual([['The Hand of Oberon', 'said', '2017-02-03']]);
    const { key } = await one('The Hand of Oberon');
    await add({ title: 'No Day' });
    await add({ key });
    expect((await finished()).count).toBe(2);
    // It isn't among the histories.
    expect((await world.ask('GET', 'history', undefined, reader.token)).body).toEqual({ histories: [] });
    for (const wrong of [
      {},
      { title: ' ' },
      { title: '...', finishedOn: '2018-02-30' },
      { title: 'X', stars: 6 },
      { title: 'X', finishedOn: dayOf(today + 5 * DAY) },
    ])
      expect((await add(wrong)).status).toBe(400);
    expect((await add({ key: 'w999999' })).status).toBe(404);
  });

  it('is put right by the reader', async () => {
    const id = await bring();
    const { past } = await one('A Book of Nobody');
    expect((await change(past!, { finishedOn: '2016-01-02', stars: 3 })).status).toBe(204);
    expect(await one('A Book of Nobody')).toMatchObject({ on: '2016-01-02', stars: 3 });
    const { key } = await one('Nine Princes in Amber');
    await change(past!, { key });
    // Now it is the book that is there already.
    expect((await finished()).count).toBe(2);
    const guns = await one('The Guns of Avalon');
    await change(guns.past!, { counts: false });
    expect(await rows()).toEqual([['Nine Princes in Amber', 'goodreads', '2020-05-03']]);
    expect((await world.ask('GET', `history/${id}/unsure`, undefined, reader.token)).body as { books: UnsureBook[] }).toEqual({ books: [] });
    expect((await change(past!, { key: 'w999999' })).status).toBe(404);
    expect((await change(past!, { counts: true }, (await newcomer()).token)).status).toBe(404);
    expect((await change(999_999, { counts: true })).status).toBe(404);
  });

  it('is put right in every history that has the book', async () => {
    await bring();
    const storygraph = 'Title,Authors,Read Status,Last Date Read\nThe Guns of Avalon,Roger Zelazny,read,2021/01/02\nEmma,Jane Austen,read,2021/02/02';
    const { body } = await sendFile(world, 'history/files', 'storygraph.csv', storygraph, reader.token);
    await world.ask('POST', `history/${(body as { histories: number[] }).histories[0]}/use`, undefined, reader.token);
    expect((await finished()).count).toBe(4);

    const { past } = await one('The Guns of Avalon');
    await change(past!, { counts: false });
    expect((await finished()).count).toBe(3);
    expect(await one('The Guns of Avalon')).toBeUndefined();
    await change(past!, { counts: true, stars: 2, finishedOn: '2018-01-01' });
    expect(await one('The Guns of Avalon')).toMatchObject({ on: '2018-01-01', stars: 2 });
    expect((await finished()).count).toBe(4);
  });

  it('moves only the book that is another one', async () => {
    for (const title of ['Nine Princes in Amber', 'Princes of Nowhere']) await add({ title, author: 'Roger Zelazny' });
    const { key } = await one('Nine Princes in Amber');
    const { past } = await one('Princes of Nowhere');
    // They were taken for one work, which the reader puts right.
    await change(past!, { key });
    expect((await finished()).count).toBe(1);
    await add({ title: 'Sign of the Unicorn', author: 'Roger Zelazny' });
    const unicorn = await one('Sign of the Unicorn');
    await change(past!, { key: unicorn.key });
    expect(new Set((await finished()).books.map((book) => book.key))).toEqual(new Set([key, unicorn.key]));
  });

  it('has one list of what was said by hand, also when it is said at once', async () => {
    const titles = ['Emma', 'Persuasion', 'Sanditon'];
    await Promise.all(titles.map((title) => add({ title, author: 'Jane Austen', finishedOn: '2018-02-03' })));
    for (const title of titles) await add({ title, author: 'Jane Austen', finishedOn: '2017-02-03' });
    expect((await rows()).map(([title, , on]) => [title, on]).sort()).toEqual(titles.map((title) => [title, '2017-02-03']));
  });

  it('may be more books than Postgres takes values', async () => {
    const ids = Array.from({ length: 70_000 }, (_, at) => at + 1);
    const user = { id: reader.id, isSuperuser: true, permissions: [], contentFilters: EMPTY_CONTENT_FILTER_RULES } as unknown as RequestUser;
    const [shelf, known] = [world.app.get(ShelfService, { strict: false }), world.app.get(WorksService, { strict: false })];
    await expect(shelf.of(user, ids)).resolves.toBeInstanceOf(Map);
    await expect(known.get(ids)).resolves.toBeInstanceOf(Map);
    const owned = await shelf.owned(user);
    await expect(shelf.worksOf(user, ids)).resolves.toBeInstanceOf(Map);
    await expect(world.app.get(ReadingRepository, { strict: false }).library(reader.id, owned, ids)).resolves.toHaveLength(inLibrary.size);
    await expect(world.app.get(InfoRepository, { strict: false }).facts(ids)).resolves.toEqual(expect.any(Array));
  });

  it('needs a login, a zone and a span', async () => {
    expect((await world.ask('GET', 'reading/stats?zone=UTC&span=year', undefined, '')).status).toBe(401);
    for (const wrong of [
      'stats?zone=UTC',
      'stats?span=year',
      'stats?zone=Nowhere/Land&span=year',
      'stats?zone=UTC&span=century',
      'finished?zone=UTC&year=x',
    ])
      expect((await world.ask('GET', `reading/${wrong}`, undefined, reader.token)).status).toBe(400);
  });

  it('has the goal of the dashboard', async () => {
    await world.db
      .update(users)
      .set({ settings: { dashboardConfig: { readingGoal: 40 } } })
      .where(sql`id = ${reader.id}`);
    expect(await stats('year')).toMatchObject({ goal: 40 });
    expect(await stats('week')).not.toHaveProperty('goal');
  });
});
