import { randomUUID } from 'node:crypto';

import type { Scores } from '../../src/bookduet/advice/messages';
import { InfoService } from '../../src/bookduet/info/info.service';
import { LibraryService } from '../../src/bookduet/library/library.service';
import { authors, bookAuthors, bookMetadata, books, libraries } from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, type World } from './world';

describe('Looking up the whole library', () => {
  let world: World;
  let library: LibraryService;
  let folder: { libraryId: number; libraryFolderId: number };

  const state = async () => (await world.ask('GET', 'library')).body;
  const fantlab = () => world.asked.filter((address) => address.includes('fantlab')).length;
  const add = async (title: string, author: string, status = 'present') => {
    const [book] = await world.db
      .insert(books)
      .values({ ...folder, folderPath: randomUUID(), status })
      .returning();
    await world.db.insert(bookMetadata).values({ bookId: book.id, title });
    await world.db.insert(authors).values({ name: author }).onConflictDoNothing();
    const by = (await world.db.select().from(authors)).find((each) => each.name === author)!;
    await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
  };

  beforeAll(async () => {
    world = await createWorld();
    library = world.app.get(LibraryService, { strict: false });
    folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
  }, 60_000);

  // Others that use this database count their books.
  afterAll(async () => {
    await world?.db.delete(libraries);
    await world?.close();
  });

  it('is for the owner of the server alone', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    expect((await world.ask('GET', 'library', undefined, accessToken)).status).toBe(403);
    expect((await world.ask('PUT', 'library', { on: false }, accessToken)).status).toBe(403);
  });

  it('has the ratings before anyone asks for them, and asks for each book once', async () => {
    await add('Девять принцев Амбера', 'Роджер Желязны');
    await add('Нет такой книги', 'Никто');
    await add('Ружья Авалона', 'Роджер Желязны', 'missing');
    expect(await state()).toEqual({ on: true, done: 0, all: 2, daysLeft: 1 });
    await library.everyMinute();
    expect(await state()).toEqual({ on: true, done: 2, all: 2, daysLeft: 0 });
    const before = fantlab();
    expect(before).toBeGreaterThan(0);
    const { body } = await world.ask('POST', 'scores', { books: [{ title: 'Девять принцев Амбера', author: 'Роджер Желязны' }], look: false });
    expect((body as Scores).scores[0]?.ratings).toBeGreaterThan(7000);
    await library.everyMinute();
    expect(fantlab()).toBe(before);
  });

  it('looks a book up again an hour after the site broke down', async () => {
    await add('Владения Хаоса', 'Роджер Желязны');
    const { 'api.fantlab.ru': usual } = world.sites;
    world.sites['api.fantlab.ru'] = () => new Response('', { status: 500 });
    await library.everyMinute();
    expect(await state()).toMatchObject({ done: 2, all: 3 });
    await add('Ампир «В»', 'Виктор Пелевин');
    world.sites['api.fantlab.ru'] = usual;
    await library.everyMinute();
    expect(await state()).toMatchObject({ done: 3, all: 4 });
    const before = fantlab();
    // The hour is over.
    world.app.get(InfoService, { strict: false })['failed'].clear();
    await library.everyMinute();
    expect(await state()).toMatchObject({ done: 4, all: 4 });
    expect(fantlab()).toBeGreaterThan(before);
  });

  it('goes on with the same book when the site was silent, and stops when it is turned off', async () => {
    await add('Знак Единорога', 'Роджер Желязны');
    const { 'api.fantlab.ru': usual } = world.sites;
    world.sites['api.fantlab.ru'] = () => new Response('', { status: 429 });
    await library.everyMinute();
    await library.everyMinute();
    expect(await state()).toMatchObject({ on: true, done: 4, all: 5 });
    world.sites['api.fantlab.ru'] = usual;
    expect((await world.ask('PUT', 'library', { on: false })).status).toBe(204);
    await library.everyMinute();
    expect(await state()).toMatchObject({ on: false, done: 4, all: 5 });
  });
});
