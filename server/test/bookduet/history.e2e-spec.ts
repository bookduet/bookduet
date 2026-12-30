import { randomUUID } from 'node:crypto';
import { readdir } from 'node:fs/promises';
import { join } from 'node:path';
import { sql } from 'drizzle-orm';

import type { BroughtHistory, CameHistory, HistoryBooks, HistoryDetails, HistoryOutcome, HistoryProfile, UnsureBook } from '@bookorbit/types';
import { LinksService } from '../../src/bookduet/library/links.service';
import { storageConfig } from '../../src/config/config';
import { authors, bookAuthors, bookMetadata, books, libraries } from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { zipOf } from './history-files';
import { createWorld, sendFile, type World } from './world';

// What the pages W8, W9 and W10 ask, in the order in which a reader does.

const GOODREADS = [
  'Title,Author,ISBN,ISBN13,My Rating,Date Read,Bookshelves,Exclusive Shelf',
  'Белая гвардия,Михаил Булгаков,,,5,2025/05/03,,read',
  'Nine Princes in Amber,Roger Zelazny,,,4,2024/05/03,,read',
  'The Guns of Avalon: The Beginning,Roger Zelazny,,,0,2023/05/03,,read',
  'A Book of Nobody,No One,,,0,2023/04/03,,read',
  'The Gruffalo,Julia Donaldson,,,0,2022/05/03,,read',
  'Sign of the Unicorn,Roger Zelazny,,,0,,currently-reading,currently-reading',
  'Omon Ra,Victor Pelevin,,,0,,to-read,to-read',
].join('\n');

const KINDLE = {
  'Kindle.reading-insights/Kindle.reading-insights-sessions_with_adjustments.csv': [
    'ASIN,end_time,personal_document_id,product_name,reading_marketplace,start_time,total_reading_milliseconds',
    'B00AAAAAA1,2025-04-21T21:00:00Z,,Белая гвардия (Russian Edition),UK,2025-04-21T20:00:00Z,3000000',
  ].join('\n'),
};

describe('Bringing a reading history', () => {
  let world: World;
  let folder: { libraryId: number; libraryFolderId: number };

  const send = (content: string | Buffer, name: string, query = '', token?: string) => sendFile(world, `history/files${query}`, name, content, token);
  const bring = async (content: string | Buffer, name = 'goodreads.csv', query = '', token?: string): Promise<number[]> => {
    const { status, body } = await send(content, name, query, token);
    expect(status).toBe(200);
    return (body as { histories: number[] }).histories;
  };
  const get = async <T>(path: string, token?: string) => {
    const { status, body } = await world.ask('GET', `history${path}`, undefined, token);
    expect(status).toBe(200);
    return body as T;
  };
  const booksOf = async (id: number, query = '') => (await get<HistoryBooks>(`/${id}/books${query}`)).books;
  const titles = async (id: number, query = '') => (await booksOf(id, query)).map(({ title }) => title);
  const newcomer = async () => (await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext)).accessToken;
  const faultOf = async (doing: Promise<{ status: number; body: unknown }>) => {
    const { status, body } = await doing;
    return [status, (body as { errorCode?: string }).errorCode];
  };

  beforeAll(async () => {
    world = await createWorld({ multipart: true });
    folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    await world.fileRead('openlibrary').catch(() => undefined);
    for (const name of ['Roger Zelazny', 'Михаил Булгаков']) await world.ask('GET', encodeURI(`author?name=${name}`));
    // Only the library knows this one.
    const [book] = await world.db
      .insert(books)
      .values({ ...folder, folderPath: randomUUID(), status: 'present' })
      .returning();
    await world.db.insert(bookMetadata).values({ bookId: book.id, title: 'A Book of Somebody' });
    const [by] = await world.db.insert(authors).values({ name: 'Some One' }).returning();
    await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
    await world.app.get(LinksService, { strict: false }).everyMinute();
  }, 60_000);

  afterEach(() => world.db.execute(sql`truncate bookduet_own.histories cascade`));

  afterAll(async () => {
    await world.db.delete(libraries);
    await world.close();
  });

  it('shows what is in a file before any of it counts', async () => {
    const [id] = await bring(GOODREADS, 'my shelf.csv');
    const [history] = (await get<{ histories: BroughtHistory[] }>('')).histories;
    expect(history).toMatchObject({ id, format: 'goodreads', name: 'my shelf.csv', isDone: false, books: 7, counting: 5 });
    const { groups, buys } = await get<HistoryDetails>(`/${id}`);
    expect(buys).toBe(false);
    expect(Object.fromEntries(groups.map(({ group, books, counting }) => [group, [books, counting]]))).toEqual({
      ...{ Read: [4, 4], Started: [1, 1], Children: [1, 0], Unopened: [1, 0] },
    });
    // Nothing of the file stays on the server.
    const { appDataPath } = world.app.get<{ appDataPath: string }>(storageConfig.KEY, { strict: false });
    expect(await readdir(join(appDataPath, 'bookduet-history'))).toEqual([]);
  });

  it('lists its books, by group, name and order', async () => {
    const [id] = await bring(GOODREADS);
    const all = await get<HistoryBooks>(`/${id}/books`);
    expect(all.count).toBe(7);
    expect(all.books[0]).toMatchObject({ title: 'Белая гвардия', author: 'Михаил Булгаков', group: 'Read', counts: true, isFinished: true });
    expect(all.books[0]).toMatchObject({ finishedOn: '2025-05-03', stars: 5 });
    expect((await titles(id)).slice(0, 5)).toEqual([
      ...['Белая гвардия', 'Nine Princes in Amber', 'The Guns of Avalon: The Beginning', 'A Book of Nobody', 'The Gruffalo'],
    ]);
    expect(await titles(id, '?group=Children')).toEqual(['The Gruffalo']);
    expect(await titles(id, `?text=${encodeURIComponent('ZELAZNY princes')}`)).toEqual(['Nine Princes in Amber']);
    expect((await titles(id, '?order=title'))[0]).toBe('A Book of Nobody');
    expect((await titles(id, '?order=author'))[0]).toBe('The Gruffalo');
    expect(await titles(id, '?skip=6')).toHaveLength(1);
  });

  it('counts what the reader ticks: a group, or single books', async () => {
    const [id] = await bring(GOODREADS);
    const counting = async () => (await get<HistoryDetails>(`/${id}`)).counting;
    expect((await world.ask('PUT', `history/${id}/counts`, { group: 'Children', counts: true })).status).toBe(204);
    expect(await counting()).toBe(6);
    const [first, second] = await booksOf(id);
    await world.ask('PUT', `history/${id}/counts`, { books: [first.id, second.id], counts: false });
    expect(await counting()).toBe(4);
    await world.ask('PUT', `history/${id}/counts`, { counts: true });
    expect(await counting()).toBe(7);
  });

  it('knows its books, asks about those it is unsure of, and counts the rest by name', async () => {
    const [id] = await bring(GOODREADS);
    expect((await world.ask('POST', `history/${id}/use`)).status).toBe(204);
    const outcome = () => get<HistoryOutcome>(`/${id}/outcome`);
    expect(await outcome()).toMatchObject({ isDone: true, counting: 5, finished: 4, hours: 0, since: 2023, found: 3, unsure: 1, unknown: 1 });
    const { books: unsure } = await get<{ books: UnsureBook[] }>(`/${id}/unsure`);
    expect(unsure).toHaveLength(1);
    expect(unsure[0]).toMatchObject({ title: 'The Guns of Avalon: The Beginning', finishedOn: '2023-05-03', maybe: { title: 'The Guns of Avalon' } });
    const answer = (book: number, key?: string) => world.ask('PUT', `history/${id}/books/${book}/work`, key ? { key } : {});
    expect((await answer(unsure[0].id, 'w999999')).status).toBe(404);
    expect((await answer(999_999, unsure[0].maybe.key)).status).toBe(404);
    expect((await answer(unsure[0].id, unsure[0].maybe.key)).status).toBe(204);
    expect(await outcome()).toMatchObject({ found: 4, unsure: 0, unknown: 1 });
  });

  it('leaves a book as it is when the reader says so', async () => {
    const [id] = await bring(GOODREADS);
    const [{ id: book }] = (await get<{ books: UnsureBook[] }>(`/${id}/unsure`)).books;
    await world.ask('PUT', `history/${id}/books/${book}/work`, {});
    expect(await get(`/${id}/outcome`)).toMatchObject({ found: 3, unsure: 0, unknown: 2 });
    // Also when the file comes again.
    expect(await bring(GOODREADS)).toEqual([id]);
    expect(await get(`/${id}/outcome`)).toMatchObject({ unsure: 0, unknown: 2 });
  });

  it('finds the books of the library that no site knows', async () => {
    const [id] = await bring('Title,Author,Exclusive Shelf\nA Book of Somebody,Some One,read');
    expect(await get(`/${id}/outcome`)).toMatchObject({ found: 1, unknown: 0 });
    expect((await booksOf(id))[0].bookId).toEqual(expect.any(Number));
  });

  it('brings a newer file into the same history, and keeps what the reader chose', async () => {
    const [id] = await bring(GOODREADS);
    const [first] = await booksOf(id);
    await world.ask('PUT', `history/${id}/counts`, { books: [first.id], counts: false });
    await world.ask('POST', `history/${id}/use`);
    expect(await bring(`${GOODREADS}\nThe Courts of Chaos,Roger Zelazny,,,3,2026/01/01,,read`, 'newer.csv')).toEqual([id]);
    const { histories } = await get<{ histories: BroughtHistory[] }>('');
    expect(histories).toHaveLength(1);
    expect(histories[0]).toMatchObject({ name: 'newer.csv', isDone: true, books: 8, counting: 5 });
    expect((await booksOf(id, `?text=${encodeURIComponent('гвардия')}`))[0]).toMatchObject({ id: first.id, counts: false });
    // Another reader's shelf is another history.
    expect(await bring('Title,Author,Exclusive Shelf\nEmma,Jane Austen,read')).not.toEqual([id]);
  });

  it('knows from Kindle when a book was read', async () => {
    const [id, ...others] = await bring(await zipOf(KINDLE), 'Kindle.zip');
    expect(others).toEqual([]);
    expect((await booksOf(id))[0].minutes).toBe(50);
    await world.ask('PUT', `history/${id}/counts`, { counts: true });
    expect(await get(`/${id}/outcome`)).toMatchObject({ hours: 1, since: 2025 });
  });

  it('keeps when the books were read that a smaller file leaves out', async () => {
    const session = (asin: string, title: string, day: string) => `${asin},${day}T21:00:00Z,,${title},UK,${day}T20:00:00Z,3600000`;
    const [name, head] = [Object.keys(KINDLE)[0], Object.values(KINDLE)[0].split('\n')[0]];
    const sessions = [session('B1', 'Dune', '2025-04-21'), session('B2', 'Emma', '2025-04-22'), session('B3', 'Persuasion', '2025-04-23')];
    const [id] = await bring(await zipOf({ [name]: [head, ...sessions].join('\n') }), 'Kindle.zip');
    const more = session('B2', 'Emma', '2025-05-22');
    expect(await bring(await zipOf({ [name]: [head, more].join('\n') }), 'Kindle.zip')).toEqual([id]);
    const minutes = (await booksOf(id, '?order=title')).map((book) => [book.title, book.minutes]);
    expect(minutes).toEqual([
      ['Dune', 60],
      ['Emma', 120],
      ['Persuasion', 60],
    ]);
    expect(await get(`/${id}/outcome`)).toMatchObject({ hours: 4 });
  });

  it('asks what is in a table that no site writes', async () => {
    const table = 'Книга,Кто,Балл,Когда\nБелая гвардия,Булгаков,9,3/5/2025\nЧёрный маг,Булгаков,7,4/5/2025';
    const { body } = await send(table, 'mine.csv');
    const { table: look } = body as Extract<CameHistory, { table: unknown }>;
    expect(look).toMatchObject({ columns: ['Книга', 'Кто', 'Балл', 'Когда'], rows: 2, guess: { title: 0, author: null }, eitherOrder: [3] });
    expect((await get<{ histories: unknown[] }>('')).histories).toEqual([]);
    const [id] = await bring(table, 'mine.csv', '?title=0&author=1&stars=2&outOf=10&finished=3&dayFirst=true');
    expect((await booksOf(id))[0]).toMatchObject({ title: 'Чёрный маг', author: 'Булгаков', stars: 3.5, finishedOn: '2025-05-04' });
    expect((await send(table, 'mine.csv', '?title=0&outOf=7')).status).toBe(400);
  });

  it('says what is wrong with a file', async () => {
    expect(await faultOf(send('hello', 'a.txt'))).toEqual([422, 'not-a-history']);
    expect(await faultOf(send('Title,Author,Exclusive Shelf', 'a.csv'))).toEqual([422, 'empty']);
    expect(await faultOf(send((await zipOf(KINDLE)).subarray(0, 200), 'a.zip'))).toEqual([422, 'damaged']);
  });

  it('takes an import back', async () => {
    const [id] = await bring(GOODREADS);
    expect((await world.ask('DELETE', `history/${id}`)).status).toBe(204);
    expect((await get<{ histories: unknown[] }>('')).histories).toEqual([]);
    expect((await world.ask('GET', `history/${id}`)).status).toBe(404);
  });

  it("shows nobody another reader's history", async () => {
    const [id] = await bring(GOODREADS);
    const token = await newcomer();
    expect(await get('', token)).toEqual({ histories: [] });
    const [book] = await booksOf(id);
    for (const [method, path, body] of [
      ['GET', '', undefined],
      ['GET', '/books', undefined],
      ['GET', '/outcome', undefined],
      ['GET', '/unsure', undefined],
      ['PUT', '/counts', { counts: true }],
      ['POST', '/use', undefined],
      ['PUT', `/books/${book.id}/work`, {}],
      ['DELETE', '', undefined],
    ] as const)
      expect((await world.ask(method, `history/${id}${path}`, body, token)).status, `${method} ${path}`).toBe(404);
  });

  describe('from an account', () => {
    const mark = (name: string, stars: number) => ({ work_name: name, work_author: 'Роджер Желязны', mark: `${stars}`, work_type: 'роман' });

    it('reads a public profile of FantLab', async () => {
      const usual = world.sites['api.fantlab.ru'];
      world.sites['api.fantlab.ru'] = (address, init) => {
        const path = new URL(address).pathname + new URL(address).search;
        if (path === '/userlogin?usersearch=reader') return Response.json({ user_id: 123 });
        if (path === '/user/123') return Response.json({ user_id: '123', login: 'reader', markcount: '2' });
        if (path.startsWith('/user/123/marks')) return Response.json({ items: [mark('Девять принцев Амбера', 9), mark('Ружья Авалона', 8)] });
        if (path.startsWith('/userlogin')) return Response.json({ user_id: 0 });
        return usual(address, init);
      };
      const profile = await get<HistoryProfile>('/accounts/fantlab?name=reader');
      expect(profile).toEqual({ id: '123', name: 'reader', books: 2 });
      expect((await world.ask('GET', 'history/accounts/fantlab?name=nobody')).status).toBe(404);
      const { body } = await world.ask('POST', 'history/accounts/fantlab', { id: '123', name: 'reader' });
      const [id] = (body as { histories: number[] }).histories;
      expect((await get<{ histories: BroughtHistory[] }>('')).histories[0]).toMatchObject({ format: 'fantlab', name: 'reader', books: 2 });
      // They are the books that the reader's library has in English.
      expect(await get(`/${id}/outcome`)).toMatchObject({ found: 2 });
      expect((await world.ask('POST', 'history/accounts/fantlab', { name: 'reader' })).status).toBe(404);
      expect((await world.ask('GET', 'history/accounts/nowhere?name=x')).status).toBe(404);
    });

    it("reads Hardcover with the reader's key, and says when there is none", async () => {
      expect(await faultOf(world.ask('POST', 'history/accounts/hardcover', { name: 'me' }))).toEqual([422, 'wrong-key']);
      await world.ask('PUT', 'sources/hardcover', { token: 'secret' });
      const book = { title: 'Dune', cached_contributors: [{ author: { name: 'Frank Herbert' }, contribution: null }] };
      world.sites['api.hardcover.app'] = (_, init) =>
        (init.headers as Record<string, string>).authorization === 'Bearer secret'
          ? Response.json({ data: { me: [{ user_books: [{ status_id: 3, rating: 4, last_read_date: '2025-05-03', book }] }] } })
          : new Response(null, { status: 401 });
      const { body } = await world.ask('POST', 'history/accounts/hardcover', { name: 'me' });
      const [id] = (body as { histories: number[] }).histories;
      expect((await booksOf(id))[0]).toMatchObject({ title: 'Dune', author: 'Frank Herbert', stars: 4, finishedOn: '2025-05-03' });
      await world.ask('PUT', 'sources/hardcover', { token: 'old' });
      expect(await faultOf(world.ask('POST', 'history/accounts/hardcover', { name: 'me' }))).toEqual([422, 'wrong-key']);
    });
  });
});
