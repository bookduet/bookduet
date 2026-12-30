import { randomUUID } from 'node:crypto';
import { sql } from 'drizzle-orm';

import type { HomeArrangement, LastOpen, NextPart, ShownBook, WeekAndGoal } from '@bookorbit/types';
import { marks, places, websites } from '../../src/bookduet/db/schema';
import { InfoRepository } from '../../src/bookduet/info/info.repository';
import { LinksService } from '../../src/bookduet/library/links.service';
import { WorksService } from '../../src/bookduet/works/works.service';
import {
  authors,
  bookAuthors,
  bookFiles,
  bookGenres,
  bookMetadata,
  books,
  bookSeries,
  bookSeriesMemberships,
  genres,
  libraries,
  readingProgress,
  userBookStatus,
  userContentFilterGenres,
  userLibraryAccess,
  users,
} from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, sendFile, type World } from './world';

// What the pages W1 and W2 ask.

const MINUTE = 60_000;
const GOODREADS = [
  'Title,Author,ISBN,ISBN13,My Rating,Date Read,Bookshelves,Exclusive Shelf',
  'Nine Princes in Amber,Roger Zelazny,,,4,2020/05/03,,read',
  'Lord of Light,Roger Zelazny,,,5,2019/05/03,,read',
  'Guards,Terry Pratchett,,,5,2021/05/03,,read',
].join('\n');

/** Title, author, the series as the library has it. */
const LIBRARY: [string, string, [string, string]?][] = [
  ['The Guns of Avalon', 'Roger Zelazny'],
  ['Sign of the Unicorn', 'Roger Zelazny'],
  ['Jack of Shadows', 'Roger Zelazny'],
  ['Roadmarks', 'Roger Zelazny'],
  ['Men at Arms', 'Terry Pratchett', ['The City Watch', '2']],
  ['Guards', 'Terry Pratchett', ['The City Watch', '1']],
  ['Жизнь Пи', 'Янн Мартел'],
  ['...', 'Roger Zelazny'],
];

describe('Home', () => {
  let world: World;
  let reader: { id: number; token: string };
  const inLibrary = new Map<string, number>();
  const known = new Map<string, number>();

  const get = async <T>(path: string, token = reader.token) => {
    const { status, body } = await world.ask('GET', path, undefined, token);
    expect(status).toBe(200);
    return body as T;
  };
  const row = async (name: string) => (await get<{ books: ShownBook[] }>(`home/${name}`)).books;
  const titles = async (name: string) => (await row(name)).map(({ title }) => title);
  const next = async () => (await get<{ parts: NextPart[] }>('home/next')).parts;
  const arrange = async (home: object) => (await world.ask('PUT', 'home', home, reader.token)).status;
  /** One who may only see some of it needs to be let in. */
  const guest = async () => {
    const { accessToken: token, userId: id } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    return { token, id };
  };
  const newcomer = async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await world.db
      .update(users)
      .set({ isSuperuser: true })
      .where(sql`id = ${userId}`);
    return { token: accessToken, id: userId };
  };
  const bring = async () => {
    const { body } = await sendFile(world, 'history/files', 'goodreads.csv', GOODREADS, reader.token);
    const [id] = (body as { histories: number[] }).histories;
    expect((await world.ask('POST', `history/${id}/use`, undefined, reader.token)).status).toBe(204);
  };
  const status = (title: string, what: 'reading' | 'want_to_read' | 'read', at = new Date()) =>
    world.db.insert(userBookStatus).values({ userId: reader.id, bookId: inLibrary.get(title)!, status: what, source: 'manual', updatedAt: at });
  const mark = (title: string, what: 'Want' | 'Never', at = new Date()) =>
    world.db.insert(marks).values({ userId: reader.id, workId: known.get(title)!, mark: what, at });
  const tell = async (title: string, author: string, ratings: [number, number], more: object = {}) => {
    const told = { id: title, names: [{ title, author, language: 'en' }], language: 'en', ...more };
    const id = await world.app.get(WorksService, { strict: false }).take('openlibrary', told);
    await world.app.get(InfoRepository, { strict: false }).tell(id, 'openlibrary', '', { ...told, value: ratings[0], ratings: ratings[1] }, 2);
    known.set(title, id);
  };

  beforeAll(async () => {
    world = await createWorld({ multipart: true });
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    const amber = (number: number) => ({ series: { name: 'The Chronicles of Amber', number } });
    await tell('Nine Princes in Amber', 'Roger Zelazny', [4.2, 9000], amber(1));
    await tell('The Guns of Avalon', 'Roger Zelazny', [4.3, 8000], amber(2));
    await tell('Sign of the Unicorn', 'Roger Zelazny', [4.1, 7000], amber(3));
    await tell('Lord of Light', 'Roger Zelazny', [4.4, 9000]);
    await tell('Jack of Shadows', 'Roger Zelazny', [3.9, 5000]);
    await tell('Roadmarks', 'Roger Zelazny', [3.5, 900]);
    await tell('Emma', 'Jane Austen', [4, 90_000]);
    const folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    const [writers, series] = [new Map<string, number>(), new Map<string, number>()];
    for (const [at, [title, by, part]] of LIBRARY.entries()) {
      if (!writers.has(by)) writers.set(by, (await world.db.insert(authors).values({ name: by }).returning())[0].id);
      const [book] = await world.db
        .insert(books)
        .values({ ...folder, folderPath: randomUUID(), status: 'present', addedAt: new Date(Date.now() - (LIBRARY.length - at) * MINUTE) })
        .returning();
      await world.db.insert(bookMetadata).values({ bookId: book.id, title });
      await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: writers.get(by)! });
      inLibrary.set(title, book.id);
      if (!part) continue;
      const [name, seriesIndex] = part;
      if (!series.has(name)) {
        const [row] = await world.db.insert(bookSeries).values({ name, normalizedName: name.toLowerCase() }).returning();
        series.set(name, row.id);
      }
      await world.db.insert(bookSeriesMemberships).values({ bookId: book.id, seriesId: series.get(name)!, seriesIndex });
    }
    await world.app.get(LinksService, { strict: false }).everyMinute();
  }, 60_000);

  beforeEach(async () => (reader = await newcomer()));
  afterAll(async () => {
    await world.db.delete(libraries);
    await world.db.delete(bookSeries);
    await world.close();
  });

  it('comes with seven parts, and is then as the reader arranged it', async () => {
    const parts = ['Continue', 'Week', 'Pick', 'Series', 'BecauseOf', 'Bestsellers', 'Added'];
    expect(await get<HomeArrangement>('home')).toEqual({ parts });
    expect(await arrange({ parts: ['Streak', 'Continue'], list: { country: 'gb', id: 'apple-books' } })).toBe(204);
    expect(await get<HomeArrangement>('home')).toEqual({ parts: ['Streak', 'Continue'], list: { country: 'GB', id: 'apple-books' } });
    // Ratings are another choice of the same reader.
    expect(await get('website/choice')).toMatchObject({ showsRatings: true });
    expect(await arrange({ parts: [] })).toBe(204);
    expect(await get<HomeArrangement>('home')).toEqual({ parts: [] });
    reader = await newcomer();
    expect(await get<HomeArrangement>('home')).toEqual({ parts });
  });

  it('refuses what is no arrangement, and leaves out parts it does not know', async () => {
    for (const wrong of [
      {},
      { parts: 'Week' },
      { parts: ['Week', 'Week'] },
      { parts: ['Weather'] },
      { parts: [], list: { country: 'Britain', id: 'a' } },
    ])
      expect(await arrange(wrong)).toBe(400);
    for (const path of ['home', 'home/next', 'home/added', 'home/wanted', 'home/authors', 'home/last-open', 'reading/week?zone=UTC'])
      expect((await world.ask('GET', path, undefined, '')).status).toBe(401);
    await world.db.insert(websites).values({ userId: reader.id, home: { parts: ['Weather', 'Week'] } as unknown as HomeArrangement });
    expect(await get<HomeArrangement>('home')).toEqual({ parts: ['Week'] });
  });

  it('has what was added last, by the name it has in the library', async () => {
    expect(await titles('added')).toEqual(LIBRARY.map(([title]) => title).reverse());
    const [unknown, pi] = await row('added');
    expect(unknown).toEqual({
      key: `b${inLibrary.get('...')}`,
      title: '...',
      author: 'Roger Zelazny',
      genres: [],
      bookId: inLibrary.get('...'),
      state: 'Yours',
    });
    expect(pi).toMatchObject({ title: 'Жизнь Пи', author: 'Янн Мартел', bookId: inLibrary.get('Жизнь Пи') });
    expect((await row('added')).find(({ title }) => title === 'The Guns of Avalon')).toMatchObject({ score: expect.any(Number), ratings: 8000 });
  });

  it('has what the reader wants to read, the last one said first', async () => {
    const ago = (minutes: number) => new Date(Date.now() - minutes * MINUTE);
    await mark('Emma', 'Want', ago(5));
    await status('Roadmarks', 'want_to_read', ago(3));
    await status('...', 'want_to_read', ago(1));
    await mark('Jack of Shadows', 'Want', ago(9));
    await mark('Roadmarks', 'Want', ago(20));
    await status('The Guns of Avalon', 'read');
    await mark('The Guns of Avalon', 'Want');
    expect(await titles('wanted')).toEqual(['...', 'Roadmarks', 'Emma', 'Jack of Shadows']);
    expect((await row('wanted'))[2]).not.toHaveProperty('bookId');
  });

  it('has the best unread books of the authors that were read most', async () => {
    expect(await titles('authors')).toEqual([]);
    await bring();
    // Two by Zelazny were read, one by Pratchett: three of the first, the best first, and one of the other in between.
    expect(await titles('authors')).toEqual(['The Guns of Avalon', 'Men at Arms', 'Sign of the Unicorn', 'Jack of Shadows']);
    await status('The Guns of Avalon', 'reading');
    await mark('Sign of the Unicorn', 'Never');
    expect(await titles('authors')).toEqual(['Jack of Shadows', 'Men at Arms', 'Roadmarks', '...']);
  });

  it('has the next parts of series: those that a site knows, and those of the library', async () => {
    expect(await next()).toEqual([]);
    await bring();
    expect(await next()).toMatchObject([
      { book: { title: 'Men at Arms', bookId: inLibrary.get('Men at Arms') }, series: 'The City Watch', number: 2, after: 'Guards' },
      { book: { title: 'The Guns of Avalon', ratings: 8000 }, series: 'The Chronicles of Amber', number: 2, after: 'Nine Princes in Amber' },
    ]);
    await status('The Guns of Avalon', 'reading');
    await mark('Nine Princes in Amber', 'Want');
    expect((await next()).map(({ after }) => after)).toEqual(['Guards']);
  });

  it('knows where a book was last open', async () => {
    const lastOpen = async () => (await get<{ books: LastOpen[] }>('home/last-open')).books;
    await status('The Guns of Avalon', 'reading');
    await status('Roadmarks', 'reading');
    await status('Jack of Shadows', 'want_to_read');
    expect(await lastOpen()).toEqual([]);
    const at = (minutes: number) => new Date(Math.floor(Date.now() / 1000) * 1000 - minutes * MINUTE);
    const place = { userId: reader.id, device: 'phone', name: 'Find N6', kind: 'text' as const, fraction: 0.3 };
    await world.db.insert(places).values({ ...place, workId: known.get('The Guns of Avalon')!, seenAt: at(20) });
    const open = async (title: string, lastReadAt: Date) => {
      const bookId = inLibrary.get(title)!;
      const [{ libraryFolderId }] = await world.db
        .select()
        .from(books)
        .where(sql`id = ${bookId}`);
      const [file] = await world.db
        .insert(bookFiles)
        .values({
          bookId,
          libraryFolderId,
          ino: BigInt(bookId),
          absolutePath: `/tmp/${randomUUID()}`,
          relPath: title,
          sizeBytes: 1,
          mtime: new Date(),
          format: 'epub',
        } as never)
        .returning();
      await world.db.insert(readingProgress).values({ userId: reader.id, bookFileId: file.id, percentage: 30, lastReadAt });
    };
    // The app tells BookOrbit how far the reader is a moment later.
    await open('The Guns of Avalon', at(19));
    await open('Roadmarks', at(5));
    const all = await lastOpen();
    expect(all).toHaveLength(2);
    expect(all).toContainEqual({ bookId: inLibrary.get('The Guns of Avalon'), at: at(19).getTime(), onPhone: true });
    expect(all).toContainEqual({ bookId: inLibrary.get('Roadmarks'), at: at(5).getTime(), onPhone: false });
  });

  it('has nothing of a library or a genre that the reader may not see', async () => {
    reader = await guest();
    const shown = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    const [genre] = await world.db.insert(genres).values({ name: 'Not for this reader' }).returning();
    const [{ authorId }] = await world.db
      .select()
      .from(bookAuthors)
      .where(sql`book_id = ${inLibrary.get('Roadmarks')}`);
    const add = async (title: string, isFiltered = false) => {
      const [{ id: bookId }] = await world.db
        .insert(books)
        .values({ ...shown, folderPath: randomUUID(), status: 'present' })
        .returning();
      await world.db.insert(bookMetadata).values({ bookId, title });
      await world.db.insert(bookAuthors).values({ bookId, authorId });
      if (isFiltered) await world.db.insert(bookGenres).values({ bookId, genreId: genre.id });
      inLibrary.set(title, bookId);
    };
    try {
      await add('Eye of Cat');
      await add('Damnation Alley', true);
      await world.app.get(LinksService, { strict: false }).everyMinute();
      await world.db.insert(userLibraryAccess).values({ userId: reader.id, libraryId: shown.libraryId });
      await world.db.insert(userContentFilterGenres).values({ userId: reader.id, genreId: genre.id, filterType: 'exclude' });
      await bring();
      for (const title of ['Eye of Cat', 'Damnation Alley', 'Roadmarks']) await status(title, 'want_to_read');
      for (const title of ['Jack of Shadows', 'Guards']) await status(title, 'reading');
      for (const name of ['added', 'wanted', 'authors']) expect([name, await titles(name)]).toEqual([name, ['Eye of Cat']]);
      expect(await next()).toEqual([]);
      const place = { userId: reader.id, device: 'phone', name: 'Find N6', kind: 'text' as const, fraction: 0.3, seenAt: new Date() };
      await world.db.insert(places).values({ ...place, workId: known.get('Jack of Shadows')! });
      expect(await get('home/last-open')).toEqual({ books: [] });
    } finally {
      await world.db.delete(libraries).where(sql`id = ${shown.libraryId}`);
      await world.db.delete(genres).where(sql`id = ${genre.id}`);
    }
  });

  it('tells of the week and the year', async () => {
    expect(await get<WeekAndGoal>('reading/week?zone=Europe/London')).toMatchObject({ minutes: 0, before: 0, finished: 0, brought: [] });
    expect((await world.ask('GET', 'reading/week', undefined, reader.token)).status).toBe(400);
  });
});
