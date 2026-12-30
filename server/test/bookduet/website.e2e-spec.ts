import { randomUUID } from 'node:crypto';
import { eq, sql } from 'drizzle-orm';

import type {
  BestAuthors,
  BestRated,
  Bestsellers,
  BookCard,
  BookOffers,
  BookPage,
  LibraryScore,
  RatingSources,
  Rule,
  ShownBook,
  SortSpec,
} from '@bookorbit/types';
import { ChoicesService } from '../../src/bookduet/info/choices.service';
import { marks, works } from '../../src/bookduet/db/schema';
import { LinksService } from '../../src/bookduet/library/links.service';
import { ShelfService } from '../../src/bookduet/shelf/shelf.service';
import { WebsiteService } from '../../src/bookduet/website/website.service';
import { WorksService } from '../../src/bookduet/works/works.service';
import { authors, bookAuthors, bookMetadata, books, libraries, userBookStatus, users } from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, type World } from './world';

describe('What our pages of the website ask', () => {
  let world: World;
  let links: LinksService;
  let folder: { libraryId: number; libraryFolderId: number };
  let adminId: number;
  const ids: Record<string, number> = {};

  const add = async (title: string, author: string) => {
    const [book] = await world.db
      .insert(books)
      .values({ ...folder, folderPath: randomUUID(), status: 'present' })
      .returning();
    await world.db.insert(bookMetadata).values({ bookId: book.id, title });
    await world.db.insert(authors).values({ name: author }).onConflictDoNothing();
    const by = (await world.db.select().from(authors)).find((each) => each.name === author)!;
    await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
    return (ids[title] = book.id);
  };
  const get = async <T>(path: string, token?: string) => {
    const { status, body } = await world.ask('GET', `website/${encodeURI(path)}`, undefined, token);
    expect(status).toBe(200);
    return body as T;
  };
  const newcomer = () => createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
  const best = (more = '', token?: string) => get<BestRated>(`best?${more}`, token);
  const named = (all: ShownBook[], title: string) => all.find((book) => book.title === title);
  const titles = (all: ShownBook[]) => all.map((book) => book.title);

  beforeAll(async () => {
    world = await createWorld();
    links = world.app.get(LinksService, { strict: false });
    adminId = (await world.db.execute<{ id: number }>(sql`select id from users where is_superuser order by id limit 1`)).rows[0].id;
    folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    for (const path of ['author?name=Roger Zelazny', 'author?name=Виктор Пелевин', 'author?name=Михаил Булгаков', 'bestsellers?country=GB'])
      await world.ask('GET', encodeURI(path));
    for (const [title, author] of [
      ['Омон Ра', 'Виктор Пелевин'],
      ['Generation «П»', 'Виктор Пелевин'],
      ['Белая гвардия', 'Михаил Булгаков'],
      ['The Courts of Chaos', 'Roger Zelazny'],
      ['Nine Princes in Amber', 'Roger Zelazny'],
    ])
      await world.ask('POST', 'score', { title, author });
    await add('Омон Ра', 'Виктор Пелевин');
    await add('Девять принцев Амбера', 'Роджер Желязны');
    await add('***', 'Никто');
    await links.everyMinute();
  }, 60_000);

  // Others that use this database count their books.
  afterAll(async () => {
    await world?.db.delete(libraries);
    await world?.close();
  });

  it('says which of the bestsellers are the reader’s, the well and often rated first, with their place in the shop', async () => {
    const { country, lists, isAll } = await get<Bestsellers>('bestsellers?country=gb');
    expect([country, isAll]).toEqual(['GB', true]);
    expect(lists.map(({ id, audio }) => [id, audio])).toEqual([
      ['apple-books', false],
      ['apple-audiobooks', true],
    ]);
    const [{ books: sold, updatedAt }] = lists;
    expect(Date.now() - updatedAt).toBeLessThan(60_000);
    expect(titles(sold)[0]).toBe('The Courts of Chaos');
    expect(sold.map((book) => book.place).sort()).toEqual([1, 2, 3]);
    expect(named(sold, 'Омон Ра')).toMatchObject({ bookId: ids['Омон Ра'], state: 'Yours', genres: ['science-fiction'] });
    expect(named(sold, 'The Courts of Chaos')).not.toHaveProperty('state');
    expect((await world.ask('GET', 'website/bestsellers?country=nowhere')).status).toBe(400);
  });

  it('knows a translation in the library for the same book, and calls it by its name there', async () => {
    const { books: found } = await best('genre=fantasy');
    expect(titles(found)).not.toContain('Nine Princes in Amber');
    expect(named(found, 'Девять принцев Амбера')).toMatchObject({ bookId: ids['Девять принцев Амбера'], state: 'Yours' });
  });

  it('gives the best of the library alone, from a score on, and none of an unknown genre', async () => {
    const mine = await best('mine=true');
    expect(titles(mine.books).sort()).toEqual(['Девять принцев Амбера', 'Омон Ра']);
    expect(mine.count).toBe(2);
    const all = await best();
    const middle = all.books.map((book) => book.score!).sort()[Math.floor(all.books.length / 2)];
    const above = await best(`above=${middle}`);
    expect(above.count).toBe(all.books.filter((book) => book.score! >= middle).length);
    expect(above.count).toBeLessThan(all.count);
    expect(await best('genre=nonsense')).toEqual({ books: [], count: 0 });
  });

  it('gives what a site gives away', async () => {
    expect((await best('free=true')).books).toEqual([]);
    const [{ key }] = (await best('genre=classics')).books;
    await world.db.execute(sql`insert into bookduet_own.facts (work_id, source, address, depth)
      values (${Number(key.slice(1))}, 'librivox', 'https://librivox.org/a-book', 1)
      on conflict (work_id, source, country) do update set address = excluded.address`);
    expect((await best('free=true&genre=classics')).books.map((book) => book.key)).toEqual([key]);
    const { offers } = await get<BookOffers>(`books/${key}/offers?country=GB`);
    expect(offers[0]).toMatchObject({ name: 'LibriVox', address: 'https://librivox.org/a-book', isFree: true, rights: 'Kept' });
    expect(offers.slice(1).length).toBeGreaterThan(0);
    expect(offers.slice(1).every((offer) => !offer.isFree)).toBe(true);
  });

  it('gives the best authors of a genre, of the library alone too, and the books of one', async () => {
    const all = await get<BestAuthors>('authors?genre=fantasy');
    expect(all.authors.map(({ name }) => name)).toContain('Roger Zelazny');
    const mine = await get<BestAuthors>('authors?mine=true');
    expect(mine.authors.map(({ name }) => name).sort()).toEqual(['Roger Zelazny', 'Виктор Пелевин']);
    const { books: written } = await get<{ books: ShownBook[] }>('author?name=Виктор Пелевин');
    expect(named(written, 'Омон Ра')).toMatchObject({ state: 'Yours' });
  });

  it('has the page of a book, with every site and what is like it', async () => {
    const { key } = named((await best()).books, 'Белая гвардия')!;
    const page = await get<BookPage>(`books/${key}`);
    expect(page).toMatchObject({ text: 'Киев, зима 1918 года.', pages: 312, book: { key, author: 'Михаил Булгаков' } });
    expect(page.genres).toContainEqual({ id: 'classics', name: 'Классика' });
    expect(page.ratings!.sources.map(({ id }) => id).sort()).toEqual(['fantlab', 'openlibrary']);
    expect(page.ratings!.ratings).toBe(3100);
    expect(page.alike.length).toBeGreaterThan(0);
    expect((await world.ask('GET', 'website/books/w999999')).status).toBe(404);
    expect((await world.ask('GET', 'website/books/nonsense')).status).toBe(404);
  });

  it('keeps what a reader says of a book, also when it turns out to be another', async () => {
    const { key } = named((await best()).books, 'Белая гвардия')!;
    const put = async (mark: string | null) => (await world.ask('PUT', `website/books/${key}/mark`, { mark })).status;
    const now = async () => (await get<BookPage>(`books/${key}`)).book;
    expect(await put('Want')).toBe(204);
    expect(await now()).toMatchObject({ mark: 'Want' });
    expect(await now()).not.toHaveProperty('state');
    expect(await put('Read')).toBe(204);
    expect(await now()).toMatchObject({ mark: 'Read', state: 'Read' });
    expect(await put('Nonsense')).toBe(400);

    // Under a key that this book had before.
    const [old] = await world.db
      .insert(works)
      .values({ title: 'Белая гвардия', author: 'М. Булгаков', sameAs: Number(key.slice(1)) })
      .returning();
    await world.db.update(marks).set({ workId: old.id, mark: 'Never' });
    expect(await now()).toMatchObject({ mark: 'Never' });
    expect(await put(null)).toBe(204);
    expect(await now()).not.toHaveProperty('mark');
  });

  it('says what the reader did with a book of the library, here or on a phone', async () => {
    const state = async (title: string) => named((await best('mine=true')).books, title)?.state;
    await world.db.insert(userBookStatus).values({ userId: adminId, bookId: ids['Омон Ра'], status: 'on_hold' });
    expect(await state('Омон Ра')).toBe('Reading');
    await world.db.update(userBookStatus).set({ status: 'skimmed' });
    expect(await state('Омон Ра')).toBe('Read');
    expect(await state('Девять принцев Амбера')).toBe('Yours');
    const { status } = await world.ask('POST', 'places', {
      ...{ book: { title: 'Девять принцев Амбера', author: 'Роджер Желязны' }, now: Date.now(), finished: { at: Date.now(), saidAt: Date.now() } },
    });
    expect(status).toBe(200);
    expect(await state('Девять принцев Амбера')).toBe('Read');
  });

  it('looks at a book anew when its name was changed', async () => {
    const id = await add('Ананасная вода', 'Виктор Пелевин');
    await links.everyMinute();
    const shelf = world.app.get(ShelfService, { strict: false });
    const admin = { id: adminId, isSuperuser: true, contentFilters: NO_FILTERS } as never;
    const work = async () => (await shelf.worksOf(admin, [id])).get(id)!;
    const before = await work();
    await world.db.update(bookMetadata).set({ title: 'Generation «П»' }).where(eq(bookMetadata.bookId, id));
    await links.everyMinute();
    expect(await work()).not.toBe(before);
    const [{ id: right }] = (await world.app
      .get(WorksService, { strict: false })
      .of([{ title: 'Generation «П»', author: 'Виктор Пелевин' }]))!.flatMap((each) => each ?? []);
    expect(await work()).toBe(right);
  });

  it('looks at a book anew when it has another author, or its author another name', async () => {
    const id = await add('Чапаев и Пустота', 'Кто-то Другой');
    await links.everyMinute();
    const called = async () => {
      const { rows } = await world.db.execute<{ author: string }>(sql`
        select w.author from bookduet_own.library_works l join bookduet_own.works w on w.id = l.work_id where l.book_id = ${id}`);
      return rows[0].author;
    };
    expect(await called()).toBe('Кто-то Другой');
    const all = await world.db.select().from(authors);
    await world.db
      .update(bookAuthors)
      .set({ authorId: all.find(({ name }) => name === 'Никто')!.id })
      .where(eq(bookAuthors.bookId, id));
    // As BookOrbit does when only the authors were changed.
    await world.db.update(books).set({ updatedAt: new Date() }).where(eq(books.id, id));
    await links.everyMinute();
    expect(await called()).toBe('Никто');

    await world.db.update(authors).set({ name: 'Некто Иной' }).where(eq(authors.name, 'Никто'));
    await links.everyNight();
    await links.everyMinute();
    expect(await called()).toBe('Некто Иной');
    await world.db.delete(books).where(eq(books.id, id));
  });

  it('shows a book that no site knows only to who has it', async () => {
    const reader = await newcomer();
    const id = await add('A private diary', 'Somebody');
    await links.everyMinute();
    const { rows } = await world.db.execute<{ key: string }>(sql`select 'w' || work_id as key from bookduet_own.library_works where book_id = ${id}`);
    const [{ key }] = rows;
    const asked = (token?: string) =>
      Promise.all(['', '/offers?country=GB'].map(async (what) => (await world.ask('GET', `website/books/${key}${what}`, undefined, token)).status));
    expect(await asked(reader.accessToken)).toEqual([404, 404]);
    expect((await world.ask('PUT', `website/books/${key}/mark`, { mark: 'Want' }, reader.accessToken)).status).toBe(404);
    expect(await asked()).toEqual([200, 200]);
    await world.db.delete(books).where(eq(books.id, id));
  });

  it('keeps the country of the reader while they look at the shops of another', async () => {
    await get('bestsellers?country=DE');
    await get(`books/${(await best()).books[0].key}/offers?country=FR`);
    expect((await get<{ country: string }>('choice')).country).toBe('GB');
    const used = await world.app.get(ChoicesService, { strict: false }).of(adminId);
    expect(new Set(used.map(({ country }) => country))).toEqual(new Set(['GB']));
  });

  it('has the scores of the library, and sorts by them', async () => {
    const { body } = await world.ask('POST', 'website/scores', { bookIds: Object.values(ids) });
    const scores = body as LibraryScore[];
    expect(scores.map(({ bookId }) => bookId).sort()).toEqual([ids['Омон Ра'], ids['Девять принцев Амбера'], ids['Ананасная вода']].sort());
    const { rows } = await world.db.execute<{ book_id: number; score: number; ratings: number }>(sql`
      select book_id, score, ratings from bookduet_own.library_scores where user_id = ${adminId} order by worth desc`);
    expect(rows).toHaveLength(3);
    for (const { book_id, score, ratings } of rows)
      expect(scores.find(({ bookId }) => bookId === book_id)).toEqual({ bookId: book_id, score: expect.closeTo(score, 1), ratings });
    const { ratings } = await get<{ ratings: BookPage['ratings'] }>(`ratings/${ids['Омон Ра']}`);
    expect(ratings!.sources.map(({ id }) => id)).toContain('fantlab');
    expect(await get(`ratings/${ids['***']}`)).toEqual({ ratings: null });
  });

  it('sorts and filters the library by them, for each reader', async () => {
    const query = async (sort: SortSpec[], rules: Rule[] = [], token = world.adminToken, collapseSeries = false) => {
      const answer = await world.app.inject({
        method: 'POST',
        url: '/api/v1/books/query',
        headers: { authorization: `Bearer ${token}` },
        payload: {
          ...(rules.length > 0 && { filter: { type: 'group', join: 'AND', rules } }),
          sort,
          pagination: { page: 0, size: 50 },
          collapseSeries,
        },
      });
      expect([answer.statusCode, answer.body]).toEqual([201, expect.any(String)]);
      return (JSON.parse(answer.body) as { items: BookCard[] }).items.map(({ id }) => id);
    };
    const { rows } = await world.db.execute<{ book_id: number; score: number }>(sql`
      select book_id, score from bookduet_own.library_scores where user_id = ${adminId} order by worth desc`);
    const order = rows.map(({ book_id }) => book_id);
    const down: SortSpec[] = [{ field: 'readersScore', dir: 'desc' }];
    expect(await query(down)).toEqual([...order, ids['***']]);
    expect(await query(down, [], world.adminToken, true)).toEqual([...order, ids['***']]);
    expect(await query([{ field: 'readersScore', dir: 'asc' }])).toEqual([...order.reverse(), ids['***']]);

    const from = (value: number): Rule => ({ type: 'rule', field: 'readersScore', operator: 'gte', value });
    const middle = rows.map(({ score }) => score).sort()[1];
    const good = rows.filter(({ score }) => score >= middle).map(({ book_id }) => book_id);
    expect((await query([], [from(middle)])).sort()).toEqual(good.sort());
    expect(good.length).toBeLessThan(3);
    expect(await query([], [from(5)])).toEqual([]);
  });

  it('scores the library before any score is shown', async () => {
    const { userId } = await newcomer();
    await world.db.execute(sql`delete from bookduet_own.scored_libraries`);
    const scored = async () => {
      await world.app.get(WebsiteService, { strict: false }).scoreAhead();
      return (await world.db.execute<{ user_id: number }>(sql`select user_id from bookduet_own.scored_libraries`)).rows.map((row) => row.user_id);
    };
    await world.db.execute(sql`update refresh_tokens set created_at = now() - interval '20 days' where user_id = ${userId}`);
    const lately = await scored();
    expect(lately).toContain(adminId);
    expect(lately).not.toContain(userId);
    await world.db.execute(sql`update refresh_tokens set created_at = now() where user_id = ${userId}`);
    expect(await scored()).toContain(userId);
  });

  it('counts other sites at once', async () => {
    const all = async () =>
      ((await world.ask('POST', 'website/scores', { bookIds: [ids['Девять принцев Амбера']] })).body as LibraryScore[])[0].ratings;
    const kept = async () =>
      (
        await world.db.execute<{ ratings: number }>(
          sql`select ratings from bookduet_own.library_scores where user_id = ${adminId} and book_id = ${ids['Девять принцев Амбера']}`,
        )
      ).rows[0].ratings;
    const before = await all();
    expect((await world.ask('PUT', 'website/sources/fantlab', { on: false })).status).toBe(204);
    expect(await kept()).toBeLessThan(before);
    expect(await all()).toBe(await kept());
    await world.ask('PUT', 'sources/fantlab', { on: true });
    expect(await all()).toBe(before);
    expect((await world.ask('PUT', 'website/sources/nonsense', { on: true })).status).toBe(404);
  });

  it('shows another reader only their libraries, and the sites that the owner chose', async () => {
    const reader = await newcomer();
    expect((await best('mine=true', reader.accessToken)).books).toEqual([]);
    expect(named((await best('', reader.accessToken)).books, 'Омон Ра')).not.toHaveProperty('bookId');
    const asked = await world.ask('POST', 'website/scores', { bookIds: [ids['Омон Ра']] }, reader.accessToken);
    expect(asked).toEqual({ status: 200, body: [] });
    expect(await get(`ratings/${ids['Омон Ра']}`, reader.accessToken)).toEqual({ ratings: null });
    expect((await world.ask('GET', 'website/sources', undefined, reader.accessToken)).status).toBe(403);
    expect((await world.ask('PUT', 'website/sources/fantlab', { on: false }, reader.accessToken)).status).toBe(403);

    const isOn = async () => {
      const { body } = await world.ask('GET', 'sources', undefined, reader.accessToken);
      return (body as { sources: { id: string; on: boolean }[] }).sources.find(({ id }) => id === 'goodreads')!.on;
    };
    expect(await isOn()).toBe(false);
    await world.ask('PUT', 'sources/goodreads', { on: true });
    expect(await isOn()).toBe(true);
    await world.ask('PUT', 'sources/goodreads', { on: false }, reader.accessToken);
    expect(await isOn()).toBe(false);
  });

  it('lets another administrator choose for everybody too', async () => {
    const [other, reader] = [await newcomer(), await newcomer()];
    await world.db.update(users).set({ isSuperuser: true }).where(eq(users.id, other.userId));
    const isOn = async () => {
      const { body } = await world.ask('GET', 'sources', undefined, reader.accessToken);
      return (body as { sources: { id: string; on: boolean }[] }).sources.find(({ id }) => id === 'audible')!.on;
    };
    expect(await isOn()).toBe(false);
    expect((await world.ask('PUT', 'website/sources/audible', { on: true }, other.accessToken)).status).toBe(204);
    expect(await isOn()).toBe(true);
    const shown = await get<RatingSources>('sources', other.accessToken);
    expect(shown.sources.find(({ id }) => id === 'audible')!.isOn).toBe(true);
    await world.ask('PUT', 'website/sources/audible', { on: false }, other.accessToken);
    expect(await isOn()).toBe(false);
    await world.db.update(users).set({ isSuperuser: false }).where(eq(users.id, other.userId));
  });

  it('takes the word of two devices at once', async () => {
    const { key } = (await best()).books[0];
    const both = await Promise.all(['Want', 'Read'].map((mark) => world.ask('PUT', `website/books/${key}/mark`, { mark })));
    expect(both.map(({ status }) => status)).toEqual([204, 204]);
    await world.ask('PUT', `website/books/${key}/mark`, { mark: null });
  });

  it('says so when a shop has not answered, which is not the same as having nothing', async () => {
    const [{ key }] = (await best()).books;
    const hosts = ['rss.marketingtools.apple.com', 'itunes.apple.com'];
    const usual = hosts.map((host) => world.sites[host]);
    expect((await get<BookOffers>(`books/${key}/offers?country=IT`)).isAll).toBe(true);
    for (const host of hosts) world.sites[host] = () => new Response('', { status: 500 });
    expect(await get<Bestsellers>('bestsellers?country=IT')).toMatchObject({ lists: [], isAll: false });
    expect((await get<BookOffers>(`books/${key}/offers?country=IT`)).isAll).toBe(false);
    for (const [at, host] of hosts.entries()) world.sites[host] = usual[at];

    // It is remembered that Russia has no chart.
    const count = () => world.asked.filter((address) => address.includes('/api/v2/ru/')).length;
    for (let time = 0; time < 2; time++) expect(await get<Bestsellers>('bestsellers?country=RU')).toMatchObject({ lists: [], isAll: true });
    expect(count()).toBe(2);

    // An empty answer takes nothing away.
    const british = (await get<Bestsellers>('bestsellers?country=GB')).lists.map(({ name }) => name);
    await world.db.execute(sql`delete from bookduet_own.asked where question = 'lists:GB'`);
    world.sites[hosts[0]] = () => ({ feed: { results: [] } });
    for (let time = 0; time < 2; time++) expect((await get<Bestsellers>('bestsellers?country=GB')).lists.map(({ name }) => name)).toEqual(british);
    world.sites[hosts[0]] = usual[0];
  });

  it('tells the owner which sites are asked, and how far the library is', async () => {
    const { sources, library } = await get<RatingSources>('sources');
    const one = (id: string) => sources.find((source) => source.id === id);
    expect(one('openlibrary')).toMatchObject({ isOn: true, rates: true, hasLists: false, isUnofficial: false, needsKey: false });
    expect(one('hardcover')).toMatchObject({ rates: true, needsKey: true, hasKey: false });
    expect(one('apple')).toMatchObject({ isOn: true, rates: false, hasLists: true });
    expect(one('nytimes')).toMatchObject({ rates: false, hasLists: true, needsKey: true });
    expect(one('goodreads')).toMatchObject({ isUnofficial: true, isForLists: false });
    expect(one('audible')).toMatchObject({ ratesNarration: true });
    expect(one('kobo')).toBeUndefined();
    expect(library).toMatchObject({ on: true, all: 4 });
  });

  it('keeps whether a reader wants to see ratings', async () => {
    expect(await get('choice')).toEqual({ showsRatings: true, country: 'GB', takesRequests: false });
    expect((await world.ask('PUT', 'website/choice', { showsRatings: false })).status).toBe(204);
    expect(await get('choice')).toEqual({ showsRatings: false, country: 'GB', takesRequests: false });
  });

  it('takes the country of a browser only when nothing is known', async () => {
    const { accessToken: token } = await newcomer();
    expect(await get('choice', token)).toEqual({ showsRatings: true, country: null, takesRequests: false });
    for (const country of ['US', 'DE']) expect((await world.ask('PUT', 'website/choice', { country }, token)).status).toBe(204);
    expect(await get('choice', token)).toEqual({ showsRatings: true, country: 'US', takesRequests: false });
  });

  it('has a name for every genre in both languages', async () => {
    const [en, ru] = [await get<{ id: string; name: string }[]>('genres/en'), await get<{ id: string; name: string }[]>('genres/ru')];
    expect(en).toContainEqual({ id: 'science-fiction', name: 'Science fiction' });
    expect(ru).toContainEqual({ id: 'science-fiction', name: 'Фантастика' });
    expect(ru).toHaveLength(en.length);
  });

  it('forgets what was deleted', async () => {
    await world.db.delete(books).where(eq(books.id, ids['Ананасная вода']));
    await world.db.execute(sql`insert into bookduet_own.websites (user_id) values (999999)`);
    await world.app.get(ShelfService, { strict: false }).forgetDeleted();
    expect((await world.db.execute(sql`select 1 from bookduet_own.websites where user_id = 999999`)).rows).toEqual([]);
    const { rows } = await world.db.execute(sql`select 1 from bookduet_own.library_works where book_id = ${ids['Ананасная вода']}`);
    expect(rows).toEqual([]);
    expect(await world.db.select().from(libraries)).not.toEqual([]);
  });
});

const NO_FILTERS = { includeTagIds: [], includeGenreIds: [], excludeTagIds: [], excludeGenreIds: [] };
