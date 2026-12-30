import { randomUUID } from 'node:crypto';

import type { ForYou, KeptOutBooks, MyTaste, SuggestedRow, Why } from '@bookorbit/types';
import { InfoRepository } from '../../src/bookduet/info/info.repository';
import { LinksService } from '../../src/bookduet/library/links.service';
import { keyOf } from '../../src/bookduet/works/work';
import { WorksService } from '../../src/bookduet/works/works.service';
import { authors, bookAuthors, bookMetadata, books, libraries, userBookStatus, users } from '../../src/db/schema';
import { eq } from 'drizzle-orm';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, sendFile, type World } from './world';

// What the page W7 and the tab W3 ask.

const GOODREADS = [
  'Title,Author,ISBN,ISBN13,My Rating,Date Read,Bookshelves,Exclusive Shelf',
  'Fantasy One,Author of Fantasy One,,,5,2025/05/03,,read',
  'Saga 1,Ann Saga,,,5,2024/05/03,,read',
  'The Gruffalo,Julia Donaldson,,,5,2022/05/03,childrens,read',
  'Horror One,Author of Horror One,,,0,,to-read,to-read',
].join('\n');

describe('My taste', () => {
  let world: World;
  let reader: { id: number; token: string };
  const keys = new Map<string, string>();
  const mine = new Map<string, number>();

  const tell = async (title: string, by: string, genres: string[], more: object = {}) => {
    const told = { id: title, names: [{ title, author: by, language: 'en' }], language: 'en', genres, ...more };
    const id = await world.app.get(WorksService, { strict: false }).take('openlibrary', told);
    await world.app.get(InfoRepository, { strict: false }).tell(id, 'openlibrary', '', { ...told, value: 4.2, ratings: 2000 }, 2);
    keys.set(title, keyOf(id));
  };
  const ask = (method: 'GET' | 'POST' | 'PUT', path: string, body?: object, token = reader.token) => world.ask(method, `taste${path}`, body, token);
  const get = async <T>(path: string) => {
    const { status, body } = await ask('GET', path);
    expect(status).toBe(200);
    return body as T;
  };
  const taste = () => get<MyTaste>('');
  const keptOut = (query = '') => get<KeptOutBooks>(`/kept-out${query}`);
  const forYou = (query = '') => get<ForYou>(`/for-you?languages=en${query}`);
  const titlesIn = (rows: SuggestedRow[]) => new Set(rows.flatMap((row) => row.books.map(({ title }) => title)));
  const bring = async () => {
    const { body } = await sendFile(world, 'history/files', 'goodreads.csv', GOODREADS, reader.token);
    const [id] = (body as { histories: number[] }).histories;
    await world.ask('POST', `history/${id}/use`, undefined, reader.token);
  };

  beforeAll(async () => {
    world = await createWorld({ multipart: true });
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    for (const name of ['One', 'Two', 'Three', 'Four', 'Five', 'Six']) {
      await tell(`Fantasy ${name}`, `Author of Fantasy ${name}`, ['Fantasy', 'Adventure'], { pages: 400 });
      await tell(`Horror ${name}`, `Author of Horror ${name}`, ['Horror']);
    }
    for (const number of [1, 2, 3]) await tell(`Saga ${number}`, 'Ann Saga', ['Fantasy'], { series: { name: 'The Saga', number } });
    const folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    for (const title of ['Fantasy Two', 'Fantasy Three']) {
      const [book] = await world.db
        .insert(books)
        .values({ ...folder, folderPath: randomUUID(), status: 'present' })
        .returning();
      await world.db.insert(bookMetadata).values({ bookId: book.id, title });
      const [by] = await world.db
        .insert(authors)
        .values({ name: `Author of ${title}` })
        .returning();
      await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
      mine.set(title, book.id);
    }
    await world.app.get(LinksService, { strict: false }).everyMinute();
  }, 60_000);

  beforeEach(async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    reader = { token: accessToken, id: userId };
    await world.db.update(users).set({ isSuperuser: true }).where(eq(users.id, userId));
  });
  afterAll(async () => {
    await world.db.delete(libraries);
    await world.close();
  });

  it('is what the reader says, one thing at a time', async () => {
    expect(await taste()).toEqual({ words: '', likes: [], never: [], popular: 2, histories: [], keptOut: 0 });
    const likes = [
      { kind: 'Genre', name: 'fantasy' },
      { kind: 'Author', name: 'Ann Saga' },
    ];
    expect((await ask('PUT', '', { likes })).status).toBe(204);
    expect((await ask('PUT', '', { words: 'Умная проза', popular: 0 })).status).toBe(204);
    expect((await ask('PUT', '', {})).status).toBe(204);
    expect(await taste()).toMatchObject({ words: 'Умная проза', likes, never: [], popular: 0 });
    for (const wrong of [
      { popular: 4 },
      { popular: null },
      { likes: [{ kind: 'Smell', name: 'Rain' }] },
      { never: [{ kind: 'Genre', name: '' }] },
      { words: 5 },
    ])
      expect((await ask('PUT', '', wrong)).status).toBe(400);
    expect((await ask('GET', '', undefined, '')).status).toBe(401);
  });

  it('keeps out what the reader refused, and what they left out of a history', async () => {
    await bring();
    await world.ask('PUT', `website/books/${keys.get('Horror Two')}/mark`, { mark: 'Never' }, reader.token);
    expect(await taste()).toMatchObject({ histories: [{ format: 'goodreads', books: 4, counting: 2 }], keptOut: 3 });
    const { books: out, count } = await keptOut();
    expect(count).toBe(3);
    expect(out.map(({ title }) => title)).toEqual(['Horror Two', 'The Gruffalo', 'Horror One']);
    expect(out[0]).toMatchObject({ key: keys.get('Horror Two'), author: 'Author of Horror Two' });
    expect(out[0].past).toBeUndefined();
    expect((await keptOut(`?text=${encodeURIComponent('GRUFFALO')}`)).count).toBe(1);
    expect(await keptOut('?skip=2')).toMatchObject({ count: 3, books: [{ title: 'Horror One' }] });
    expect(await keptOut('?skip=9')).toEqual({ count: 3, books: [] });

    expect((await ask('POST', '/kept-out/back', { key: out[0].key })).status).toBe(204);
    expect((await ask('POST', '/kept-out/back', { past: out[1].past })).status).toBe(204);
    expect((await keptOut()).books.map(({ title }) => title)).toEqual(['Horror One']);
    expect((await taste()).histories[0].counting).toBe(3);
    expect((await ask('POST', '/kept-out/back', {})).status).toBe(400);
    for (const none of [{ key: 'w999999' }, { past: 999_999 }]) expect((await ask('POST', '/kept-out/back', none)).status).toBe(404);
  });

  it('keeps out a book once, also when two histories have it', async () => {
    await bring();
    const storygraph = 'Title,Authors,Read Status,Last Date Read\nThe Gruffalo,Julia Donaldson,read,2021/01/02\nEmma,Jane Austen,read,2021/02/02';
    const { body } = await sendFile(world, 'history/files', 'storygraph.csv', storygraph, reader.token);
    await world.ask('POST', `history/${(body as { histories: number[] }).histories[0]}/use`, undefined, reader.token);
    const { books: out, count } = await keptOut();
    expect(out.map(({ title }) => title)).toEqual(['The Gruffalo', 'Horror One']);
    expect([count, (await taste()).keptOut]).toEqual([2, 2]);
    await ask('POST', '/kept-out/back', { past: out[0].past });
    expect((await keptOut()).count).toBe(1);
  });

  it('finds a book that was kept out by any word, however it is written', async () => {
    await tell('Ёлка и Война', 'Лев Толстой', ['Fantasy']);
    await world.ask('PUT', `website/books/${keys.get('Ёлка и Война')}/mark`, { mark: 'Never' }, reader.token);
    for (const text of ['Толстой', 'Ёлка', 'елка', 'война толст']) expect((await keptOut(`?text=${encodeURIComponent(text)}`)).count).toBe(1);
    expect((await keptOut(`?text=${encodeURIComponent('Чехов')}`)).count).toBe(0);
  });

  it('shapes suggestions, each with its reason', async () => {
    expect((await forYou()).from).toBe(0);
    await bring();
    await world.ask('PUT', `website/books/${keys.get('Fantasy Six')}/mark`, { mark: 'Never' }, reader.token);
    await world.db.insert(userBookStatus).values({ userId: reader.id, bookId: mine.get('Fantasy Three')!, status: 'reading', source: 'manual' });
    const { from, rows } = await forYou();
    expect(from).toBe(2);
    const all = titlesIn(rows);
    // Read, refused, begun, left out of the history, and not the next one.
    for (const title of ['Fantasy One', 'Saga 1', 'Fantasy Six', 'Fantasy Three', 'Horror One', 'Saga 3']) expect(all).not.toContain(title);
    const pick = rows.find(({ kind }) => kind === 'Pick')!.books;
    expect(pick.find(({ title }) => title === 'Saga 2')).toMatchObject({
      likedByAuthor: 1,
      because: expect.arrayContaining(['Ann Saga']),
      score: expect.any(Number),
    });
    expect(pick.find(({ title }) => title === 'Fantasy Two')).toMatchObject({ bookId: mine.get('Fantasy Two'), state: 'Yours' });
    const loved = async (language: string) => (await forYou(`&language=${language}`)).rows.find(({ kind }) => kind === 'LovedInGenres')?.about;
    expect(await loved('en')).toBe('fantasy and adventure');
    expect(await loved('ru')).toMatch(/^[а-я ]+ и [а-я ]+$/);
  });

  it('suggests from the reader’s own books when they want that', async () => {
    await bring();
    expect([...titlesIn((await forYou('&mine=true')).rows)].sort()).toEqual(['Fantasy Three', 'Fantasy Two']);
  });

  it('says of one book why it is for the reader', async () => {
    const why = (title: string) => get<Why>(`/why/${keys.get(title)}?language=en`);
    expect(await why('Saga 2')).not.toHaveProperty('likedByAuthor');
    await bring();
    expect(await why('Saga 2')).toMatchObject({ because: expect.arrayContaining(['Ann Saga']), likedByAuthor: 1 });
    expect((await why('Fantasy Two')).themes).toEqual(expect.arrayContaining(['fantasy']));
    // One that was read needs no reason.
    expect(await why('Saga 1')).toEqual({});
    expect((await ask('GET', '/why/w999999')).status).toBe(404);
    expect((await ask('GET', `/why/${keys.get('Saga 2')}?language=english`)).status).toBe(400);
  });

  it('minds what the reader said', async () => {
    await ask('PUT', '', { likes: [{ kind: 'Genre', name: 'horror' }], never: [{ kind: 'Genre', name: 'fantasy' }] });
    const all = [...titlesIn((await forYou()).rows)];
    expect(all).toContain('Horror One');
    expect(all.filter((title) => title.startsWith('Fantasy'))).toEqual([]);
  });
});
