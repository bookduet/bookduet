import { randomUUID } from 'node:crypto';
import { eq, sql } from 'drizzle-orm';

import type { BroughtHistory, HistoryBooks, HomeArrangement, KeptOutBooks, MyTaste, ReadBooks, ShownBook } from '@bookorbit/types';
import { LinksService } from '../../src/bookduet/library/links.service';
import type { Opinion, Opinions, SharedAs, SharedBook, SharedHistory, SharedNow } from '../../src/bookduet/shared/shared';
import { SharedService } from '../../src/bookduet/shared/shared.service';
import { WorksService } from '../../src/bookduet/works/works.service';
import { stars as given } from '../../src/bookduet/db/schema';
import { bookMetadata, books, libraries, userBookRatings, users } from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { pathsIn, sample, wrongIn } from './messages';
import { createWorld, sendFile, type World } from './world';

// What the app asks to have the same history, taste and stars as the website.

const GOODREADS = [
  'Title,Author,ISBN,ISBN13,My Rating,Date Read,Bookshelves,Exclusive Shelf',
  'Белая гвардия,Михаил Булгаков,,,5,2025/05/03,,read',
  'Nine Princes in Amber,Roger Zelazny,,,4,2024/05/03,,read',
  'The Gruffalo,Julia Donaldson,,,0,2022/05/03,childrens,read',
].join('\n');

describe('What the phone and the website share', () => {
  let world: World;
  let reader: { id: number; token: string };
  let owned: number;

  const ask = (method: 'GET' | 'POST' | 'PUT' | 'DELETE', path: string, body?: object, token = reader.token) => world.ask(method, path, body, token);
  const get = async <T>(path: string, token?: string) => {
    const { status, body } = await ask('GET', path, undefined, token);
    expect(status).toBe(200);
    return body as T;
  };
  const now = () => get<SharedNow>('shared');
  const book = (title: string, author: string, more: Partial<SharedBook> = {}): SharedBook => ({
    ...{ title, author, finished: true, opened: true, forChildren: false, counts: true, genres: [], sittings: [], ...more },
  });
  const history = (all: SharedBook[], format = 'kindle'): Omit<SharedHistory, 'digest' | 'based'> => ({ format, name: '', buys: true, books: all });
  const share = async (all: SharedBook[]) => {
    const { status, body } = await ask('POST', 'shared/histories', history(all));
    expect(status).toBe(200);
    return body as Required<SharedAs>;
  };
  const bring = async () => {
    const { body } = await sendFile(world, 'history/files', 'my shelf.csv', GOODREADS, reader.token);
    const [id] = (body as { histories: number[] }).histories;
    await ask('POST', `history/${id}/use`);
    return id;
  };
  const finished = async () => (await get<ReadBooks>('reading/finished?zone=UTC')).books;
  const opinionsOf = async (...named: { title: string; author: string }[]) => {
    const { status, body } = await ask('POST', 'shared/opinions', { books: named });
    expect(status).toBe(200);
    return body as Opinions;
  };
  const keep = async (...all: Opinion[]) => {
    const { status, body } = await ask('PUT', 'shared/opinions', { books: all });
    expect(status).toBe(200);
    return (body as Opinions).books;
  };
  const mark = async (key: string, as: string | null) => expect((await ask('PUT', `website/books/${key}/mark`, { mark: as })).status).toBe(204);
  const keyOfBook = async (title: string, author: string) => (await opinionsOf({ title, author })).keys[0]!;

  beforeAll(async () => {
    world = await createWorld({ multipart: true });
    const folder = await seedLibrary(world.db, { rootPath: `/tmp/${randomUUID()}`, mode: 'book_per_file' });
    const [row] = await world.db
      .insert(books)
      .values({ ...folder, folderPath: randomUUID(), status: 'present' })
      .returning();
    await world.db.insert(bookMetadata).values({ bookId: row.id, title: 'A Book of the Library' });
    owned = row.id;
    await world.app.get(LinksService, { strict: false }).everyMinute();
    // Somebody found these in Discover.
    for (const [title, author] of [
      ['Dune', 'Frank Herbert'],
      ['Persuasion', 'Jane Austen'],
    ])
      await world.app
        .get(WorksService, { strict: false })
        .take('openlibrary', { id: title, names: [{ title, author, language: 'en' }], language: 'en' });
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

  it('says what the samples say', async () => {
    for (const [name, type] of [
      ...[['shared', 'SharedNow'] as const, ['taste.request', 'SharedTaste'] as const, ['history', 'SharedHistory'] as const],
      ...[['history.request', 'SharedHistory'] as const, ['history.kept', 'SharedAs'] as const, ['opinions', 'Opinions'] as const],
      ...[
        ['opinions.request', 'OpinionsAsked'] as const,
        ['opinions.kept.request', 'OpinionsKept'] as const,
        ['home.request', 'SharedHome'] as const,
      ],
    ])
      expect([name, wrongIn(sample(name), type)]).toEqual([name, []]);

    expect((await ask('PUT', 'taste', sample('taste.request') as object)).status).toBe(204);
    expect((await ask('PUT', 'shared/home', sample('home.request') as object)).status).toBe(204);
    const first = await ask('POST', 'shared/histories', { ...(sample('history.request') as SharedHistory), based: undefined });
    expect(first.status).toBe(200);
    expect(wrongIn(first.body, 'SharedAs')).toEqual([]);
    expect(pathsIn(first.body)).toEqual(pathsIn(sample('history.kept')));

    const { id } = first.body as Required<SharedAs>;
    const [{ id: seen }] = (await get<HistoryBooks>(`history/${id}/books?group=Read`)).books;
    await ask('PUT', `history/${id}/books/${seen}/work`, { key: await keyOfBook('Белая гвардия', 'Михаил Булгаков') });
    const there = await get<SharedHistory>(`shared/histories/${id}`);
    expect(wrongIn(there, 'SharedHistory')).toEqual([]);
    expect(pathsIn(there)).toEqual(pathsIn(sample('history')));

    const shared = await now();
    expect(wrongIn(shared, 'SharedNow')).toEqual([]);
    expect(pathsIn({ ...shared, removed: [] })).toEqual(pathsIn({ ...(sample('shared') as object), removed: [] }));
    expect(shared.taste).toEqual((sample('shared') as SharedNow).taste);

    await keep({ key: await keyOfBook('Omon Ra', 'Victor Pelevin'), isOut: true });
    const { books: asked } = sample('opinions.request') as { books: { title: string; author: string }[] };
    const opinions = await opinionsOf(...asked);
    expect(wrongIn(opinions, 'Opinions')).toEqual([]);
    expect(pathsIn(opinions)).toEqual(pathsIn(sample('opinions')));
  });

  it('is for who signed in, and refuses what makes no sense', async () => {
    expect((await world.ask('GET', 'shared', undefined, '')).status).toBe(401);
    const { status } = await ask('POST', 'shared/histories', history([book('Dune', 'Frank Herbert')]));
    expect(status).toBe(200);
    for (const wrong of [
      ...[{ stars: 6 }, { stars: -1 }, { finishedOn: '2025-02-31' }, { finishedOn: 'yesterday' }, { minutes: 1.5 }, { title: '' }],
      ...[{ sittings: [{ startedAt: 1, endedAt: 'soon', millis: 1, heard: false }] }, { counts: 'yes' }, { key: 'x'.repeat(50) }],
    ])
      expect([
        wrong,
        (await ask('POST', 'shared/histories', history([{ ...book('Dune', 'Frank Herbert'), ...wrong } as SharedBook]))).status,
      ]).toEqual([wrong, 400]);
    expect((await ask('POST', 'shared/histories', history([], 'said'))).status).toBe(400);
    expect((await ask('GET', 'shared/histories/999999')).status).toBe(404);
    expect((await ask('PUT', 'shared/opinions', { books: [{ key: 'w1', isOut: false, stars: 7 }] })).status).toBe(400);
    expect((await ask('PUT', 'shared/home', { parts: ['x'.repeat(100)] })).status).toBe(400);
  });

  it('is one and the same for a reader, and another for the next', async () => {
    const { id } = await now();
    expect((await now()).id).toBe(id);
    const other = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    expect((await get<SharedNow>('shared', other.accessToken)).id).not.toBe(id);
    const mine = await share([book('Dune', 'Frank Herbert')]);
    for (const [method, body] of [['GET'], ['PUT', { ...history([]), based: mine.digest }], ['DELETE']] as const)
      expect((await ask(method, `shared/histories/${mine.id}`, body, other.accessToken)).status).toBe(404);
    expect((await now()).histories).toHaveLength(1);
  });

  describe('Histories', () => {
    const DUNE = book('Dune', 'Frank Herbert', {
      ...{ finishedOn: '2025-05-03', startedOn: '2025-04-21', stars: 4.5, minutes: 50, genres: ['sci-fi'], series: 'Dune', isbn: '9780441013593' },
      sittings: [{ startedAt: 1745265600000, endedAt: 1745269200000, millis: 3000000, heard: false }],
    });

    it('come from the phone as they are there, and count at once', async () => {
      const childrens = book('The Gruffalo', 'Julia Donaldson', { forChildren: true });
      const sent = [DUNE, childrens, book('Nobody Knows This', 'No One', { finished: false, counts: false })];
      const { id, digest } = await share(sent);
      const there = await get<SharedHistory>(`shared/histories/${id}`);
      expect(there).toEqual({ ...history([]), digest, books: expect.arrayContaining(sent) as unknown });
      expect((await now()).histories).toEqual([{ id, format: 'kindle', digest }]);
      const [first] = await finished();
      expect(first).toMatchObject({ title: 'Dune', on: '2025-05-03', source: 'kindle', stars: 4.5, minutes: 50 });
      // The server's own guess of what is for children isn't asked: the reader has seen the phone's.
      expect((await finished()).map(({ title }) => title)).toContain('The Gruffalo');
      const { histories } = await get<{ histories: BroughtHistory[] }>('history');
      expect(histories).toMatchObject([{ id, isDone: true, books: 3, counting: 2, isFromPhone: true }]);
    });

    it('that were brought on the website are there for the phone, once the reader said what counts', async () => {
      const { body } = await sendFile(world, 'history/files', 'my shelf.csv', GOODREADS, reader.token);
      const [id] = (body as { histories: number[] }).histories;
      expect((await now()).histories).toEqual([]);
      expect((await ask('GET', `shared/histories/${id}`)).status).toBe(404);
      await ask('POST', `history/${id}/use`);
      const [{ format, digest }] = (await now()).histories;
      expect(format).toBe('goodreads');
      const there = await get<SharedHistory>(`shared/histories/${id}`);
      expect(there).toMatchObject({ format, digest, name: 'my shelf.csv', buys: false });
      expect(there.books.find(({ title }) => title === 'Белая гвардия')).toMatchObject({ stars: 5, finishedOn: '2025-05-03', counts: true });
      expect(there.books.find(({ title }) => title === 'The Gruffalo')).toMatchObject({ counts: false, forChildren: true });
      expect((await get<{ histories: BroughtHistory[] }>('history')).histories[0].isFromPhone).toBe(false);
    });

    it('have another digest after each change, and the same without one', async () => {
      const id = await bring();
      const digest = async () => (await now()).histories[0].digest;
      const seen = [await digest()];
      expect(await digest()).toBe(seen[0]);
      const list = (await get<HistoryBooks>(`history/${id}/books`)).books;
      const princes = list.find(({ title }) => title.startsWith('Nine'))!.id;
      for (const change of [
        () => ask('PUT', `history/${id}/counts`, { books: [princes], counts: false }),
        () => ask('PUT', `reading/finished/${princes}`, { stars: 3 }),
        () => ask('PUT', `reading/finished/${princes}`, { finishedOn: '2024-05-04' }),
        async () => ask('PUT', `history/${id}/books/${princes}/work`, { key: await keyOfBook('Sign of the Unicorn', 'Roger Zelazny') }),
      ]) {
        expect((await change()).status).toBe(204);
        seen.push(await digest());
      }
      expect(new Set(seen).size).toBe(5);
    });

    it('are changed from the phone, unless the website changed them meanwhile', async () => {
      const first = await share([DUNE, book('Emma', 'Jane Austen', { stars: 3 })]);
      const change = (based: string, all: SharedBook[]) => ask('PUT', `shared/histories/${first.id}`, { ...history(all), based });
      const { sittings } = DUNE;
      const changed = [{ ...DUNE, stars: 5, counts: false }, book('Persuasion', 'Jane Austen', { sittings: [{ ...sittings[0], heard: true }] })];
      const second = await change(first.digest, changed);
      expect(second.status).toBe(200);
      const { digest } = second.body as SharedAs;
      const there = await get<SharedHistory>(`shared/histories/${first.id}`);
      expect(there.digest).toBe(digest);
      expect(there.books.map(({ title, stars, counts, sittings: { length } }) => [title, stars, counts, length])).toEqual([
        ...[
          ['Dune', 5, false, 1],
          ['Persuasion', undefined, true, 1],
        ],
      ]);
      // It was made for what is no longer there.
      expect((await change(first.digest, [DUNE])).status).toBe(409);
      expect((await now()).histories[0].digest).toBe(digest);
      expect((await change(digest, [DUNE])).status).toBe(200);
    });

    it('keep what the reader said on the website of which book it is', async () => {
      const id = await bring();
      const list = (await get<HistoryBooks>(`history/${id}/books`)).books;
      const unicorn = await keyOfBook('Sign of the Unicorn', 'Roger Zelazny');
      await ask('PUT', `history/${id}/books/${list.find(({ title }) => title.startsWith('Nine'))!.id}/work`, { key: unicorn });
      const { digest, ...there } = await get<SharedHistory>(`shared/histories/${id}`);
      expect(there.books.map(({ title, key }) => [title, key])).toContainEqual(['Nine Princes in Amber', unicorn]);
      const princes = await keyOfBook('Nine Princes in Amber', 'Roger Zelazny');
      const white = await keyOfBook('The White Guard', 'Mikhail Bulgakov');
      const sent = there.books.map((each) => ({
        ...each,
        key: each.title.startsWith('Nine') ? princes : each.title.startsWith('Белая') ? white : undefined,
      }));
      expect((await ask('PUT', `shared/histories/${id}`, { ...there, books: sent, based: digest })).status).toBe(200);
      expect((await get<SharedHistory>(`shared/histories/${id}`)).books.find(({ title }) => title.startsWith('Nine'))?.key).toBe(unicorn);
      // Where the reader said nothing here, the phone knows it.
      expect((await finished()).find(({ on }) => on === '2025-05-03')?.key).toBe(white);
    });

    it('that were taken out are told as such, wherever that was done', async () => {
      const [one, other] = [await share([DUNE]), await share([book('Emma', 'Jane Austen')])];
      expect((await now()).removed).toEqual([]);
      expect((await ask('DELETE', `history/${one.id}`)).status).toBe(204);
      expect((await ask('DELETE', `shared/histories/${other.id}`)).status).toBe(204);
      const { removed, histories } = await now();
      expect([removed.sort(), histories]).toEqual([[one.id, other.id].sort(), []]);
      expect((await ask('PUT', `shared/histories/${one.id}`, { ...history([DUNE]), based: one.digest })).status).toBe(404);
    });
  });

  describe('What a phone may send', () => {
    it('is one history when the answer got lost and the phone asks again', async () => {
      const all = [book('Emma', 'Jane Austen', { stars: 4.5, genres: ['Classics'] }), book('Dune', 'Frank Herbert', { finishedOn: '2025-05-03' })];
      const [one, other] = await Promise.all([share(all), share([...all].reverse())]);
      expect(other).toEqual(one);
      expect((await now()).histories).toHaveLength(1);
      expect((await share(all.slice(0, 1))).id).not.toBe(one.id);
    });

    it('has no hours that never were, and no characters that nothing can keep', async () => {
      const sitting = { startedAt: 1745265600000, endedAt: 1745269200000, millis: 3000000, heard: false };
      const never = [
        { ...sitting, endedAt: 8.64e15 },
        { ...sitting, endedAt: sitting.startedAt - 1 },
        { ...sitting, startedAt: Date.now() + 86_400_000, endedAt: Date.now() + 90_000_000 },
      ];
      const { id } = await share([book('Em\x00ma', 'Jane Austen', { isbn: '97\x008', sittings: [sitting, ...never] })]);
      const [there] = (await get<SharedHistory>(`shared/histories/${id}`)).books;
      expect(there).toMatchObject({ title: 'Emma', isbn: '978', sittings: [sitting] });
    });

    it('waits while the reader changes something else, and none of it is lost', async () => {
      const all = Array.from({ length: 300 }, (_, at) => book(`Book number ${at}`, 'Somebody', { stars: 3 }));
      const { id, digest } = await share(all);
      const [row] = (await get<HistoryBooks>(`history/${id}/books`)).books;
      const [sent] = await Promise.all([
        ask('PUT', `shared/histories/${id}`, { ...history(all.slice(1)), based: digest }),
        ask('PUT', `history/${id}/counts`, { books: [row.id], counts: false }),
      ]);
      const { histories } = await now();
      // Either was first: then the other wasn't made for it, or has another digest now.
      if (sent.status === 200) expect([(sent.body as SharedAs).digest === histories[0].digest]).toEqual([row.title === all[0].title]);
      else expect(sent.status).toBe(409);
    });
  });

  describe('Books that the reader said they read', () => {
    const said = () => get<SharedHistory>('shared/said');
    const send = async (all: SharedBook[], based?: string) =>
      ask('PUT', 'shared/said', { format: 'said', name: '', buys: false, books: all, based: based ?? (await said()).digest });

    it('go both ways, also those only ticked as read in Discover', async () => {
      expect((await said()).books).toEqual([]);
      expect((await ask('POST', 'reading/finished', { title: 'Emma', author: 'Jane Austen', finishedOn: '2025-05-03', stars: 4 })).status).toBe(204);
      const persuasion = await keyOfBook('Persuasion', 'Jane Austen');
      await mark(persuasion, 'Read');
      const there = await said();
      expect((await now()).said).toBe(there.digest);
      expect(there.books).toEqual([...[book('Emma', 'Jane Austen', { finishedOn: '2025-05-03', stars: 4 }), book('Persuasion', 'Jane Austen')]]);

      // The phone adds one, and no longer has the ticked one.
      const { status, body } = await send([...there.books.slice(0, 1), book('Dune', 'Frank Herbert')]);
      expect(status).toBe(200);
      expect((body as SharedAs).digest).toBe((await said()).digest);
      expect((await said()).books.map(({ title }) => title).sort()).toEqual(['Dune', 'Emma']);
      expect((await finished()).map(({ title }) => title).sort()).toEqual(['Dune', 'Emma']);
    });

    it('stay a tick when nothing else is said of them', async () => {
      const persuasion = await keyOfBook('Persuasion', 'Jane Austen');
      await mark(persuasion, 'Read');
      const { books: all } = await said();
      expect((await send([...all, book('Dune', 'Frank Herbert')])).status).toBe(200);
      expect((await said()).books).toHaveLength(2);
      await mark(persuasion, null);
      expect((await said()).books.map(({ title }) => title)).toEqual(['Dune']);
    });

    it('are the works that the phone knows them as', async () => {
      const dune = await keyOfBook('Dune', 'Frank Herbert');
      expect((await send([book('Дюна', 'Фрэнк Герберт', { key: dune })])).status).toBe(200);
      expect((await finished()).map(({ key }) => key)).toEqual([dune]);
    });

    it('are taken out one by one, and refused when the website knows more', async () => {
      const { digest } = await said();
      expect((await send([book('Dune', 'Frank Herbert')], digest)).status).toBe(200);
      expect((await send([], digest)).status).toBe(409);
      expect((await send([])).status).toBe(200);
      expect(await finished()).toEqual([]);
    });
  });

  describe('Stars, and books that are not for the reader', () => {
    it('are told by the names of the books, whatever they come from', async () => {
      await bring();
      await world.db.insert(userBookRatings).values({ userId: reader.id, bookId: owned, rating: 4, ratingExact: 3.5 });
      const dune = await keyOfBook('Dune', 'Frank Herbert');
      await mark(dune, 'Never');
      const { books: all, keys } = await opinionsOf({ title: 'Dune', author: 'Herbert, Frank' }, { title: '...', author: '' });
      expect(keys).toEqual([dune, null]);
      const short = all.map(({ title, stars, isOut }) => [title, stars, isOut]);
      expect(short).toHaveLength(4);
      expect(short).toEqual(
        expect.arrayContaining([
          ['Белая гвардия', 5, false],
          ['Nine Princes in Amber', 4, false],
          ['A Book of the Library', 3.5, false],
          ['Dune', undefined, true],
        ]),
      );
    });

    it('have another digest when one of them is another', async () => {
      const digest = async () => (await now()).opinions;
      const first = await digest();
      const dune = await keyOfBook('Dune', 'Frank Herbert');
      expect(await digest()).toBe(first);
      await mark(dune, 'Never');
      expect(await digest()).not.toBe(first);
      await mark(dune, null);
      expect(await digest()).toBe(first);
    });

    it('come to a book of the library where the library shows them', async () => {
      const key = await keyOfBook('A Book of the Library', '');
      expect(await keep({ key, isOut: false, stars: 4 })).toMatchObject([{ key, stars: 4 }]);
      const [row] = await world.db.select().from(userBookRatings).where(eq(userBookRatings.userId, reader.id));
      expect(row).toMatchObject({ bookId: owned, rating: 4 });
      expect(await keep({ key, isOut: false })).toEqual([{ key, isOut: false }]);
    });

    it('count more than what a history says, and stay when that is taken out', async () => {
      const id = await bring();
      const princes = await keyOfBook('Nine Princes in Amber', 'Roger Zelazny');
      const emma = await keyOfBook('Emma', 'Jane Austen');
      const given = { [princes]: 2, [emma]: 3 };
      const starsNow = async () => Object.fromEntries((await opinionsOf()).books.flatMap(({ key, stars }) => (key in given ? [[key, stars]] : [])));
      await keep({ key: princes, isOut: false, stars: 2 }, { key: emma, isOut: false, stars: 3 });
      expect(await starsNow()).toEqual(given);
      expect((await finished()).find(({ title }) => title.startsWith('Nine'))?.stars).toBe(2);
      // What the file says is still what it says, and a book with stars isn't one that was read.
      const { books: there } = await get<SharedHistory>(`shared/histories/${id}`);
      expect(there.find(({ title }) => title.startsWith('Nine'))?.stars).toBe(4);
      expect((await finished()).map(({ title }) => title)).not.toContain('Emma');
      expect((await get<SharedHistory>('shared/said')).books).toEqual([]);

      await ask('DELETE', `history/${id}`);
      expect(await starsNow()).toEqual(given);
    });

    it('are none when the reader takes them back, whatever a history says', async () => {
      await bring();
      const princes = await keyOfBook('Nine Princes in Amber', 'Roger Zelazny');
      expect(await keep({ key: princes, isOut: false })).toEqual([{ key: princes, isOut: false }]);
      expect((await opinionsOf()).books.map(({ title }) => title)).toEqual(['Белая гвардия']);
      expect((await finished()).find(({ title }) => title.startsWith('Nine'))?.stars).toBeUndefined();
    });

    it('come to a book that a history has and that does not count', async () => {
      await share([book('Emma', 'Jane Austen', { finished: false, opened: false, counts: false })]);
      const emma = await keyOfBook('Emma', 'Jane Austen');
      expect(await keep({ key: emma, isOut: false, stars: 4 })).toMatchObject([{ key: emma, stars: 4 }]);
    });

    it('are those that were given last, on the website or the phone', async () => {
      const id = await bring();
      const princes = await keyOfBook('Nine Princes in Amber', 'Roger Zelazny');
      const row = (await get<HistoryBooks>(`history/${id}/books`)).books.find(({ title }) => title.startsWith('Nine'))!.id;
      const starsNow = async () => (await opinionsOf()).books.find(({ key }) => key === princes)?.stars;
      await keep({ key: princes, isOut: false, stars: 2 });
      expect((await ask('PUT', `reading/finished/${row}`, { stars: 5 })).status).toBe(204);
      expect(await starsNow()).toBe(5);
      await keep({ key: princes, isOut: false, stars: 1 });
      expect(await starsNow()).toBe(1);
      expect((await ask('POST', 'reading/finished', { key: princes, stars: 3 })).status).toBe(204);
      expect(await starsNow()).toBe(3);
      expect((await ask('PUT', `reading/finished/${row}`, { stars: null })).status).toBe(204);
      expect(await starsNow()).toBeUndefined();
    });

    it('stay taken back in the library, also when they were given before the book came', async () => {
      const key = await keyOfBook('A Book of the Library', '');
      const starsNow = async () => (await opinionsOf()).books.find((each) => each.key === key)?.stars;
      const rate = async (rating: number | null) => {
        const at = { rating, updatedAt: new Date() };
        await world.db
          .insert(userBookRatings)
          .values({ userId: reader.id, bookId: owned, ...at })
          .onConflictDoUpdate({ target: [userBookRatings.userId, userBookRatings.bookId], set: at });
      };
      await world.db.insert(given).values({ userId: reader.id, workId: Number(key.slice(1)), stars: 4, at: new Date(Date.now() - 60_000) });
      expect(await starsNow()).toBe(4);
      await rate(5);
      expect(await starsNow()).toBe(5);
      await rate(null);
      expect(await starsNow()).toBeUndefined();
    });

    it('are the same in what the reader said of the book', async () => {
      const key = await keyOfBook('Dune', 'Frank Herbert');
      expect((await ask('POST', 'reading/finished', { key, stars: 4 })).status).toBe(204);
      const digest = (await now()).said;
      await keep({ key, isOut: false, stars: 2 });
      expect((await now()).said).not.toBe(digest);
      expect((await get<SharedHistory>('shared/said')).books).toMatchObject([{ title: 'Dune', stars: 2 }]);

      // The other way round too, before the phone tells its stars.
      const { books: said } = await get<SharedHistory>('shared/said');
      const based = (await now()).said;
      const told = await ask('PUT', 'shared/said', {
        format: 'said',
        name: '',
        buys: false,
        based,
        books: said.map((each) => ({ ...each, stars: 5 })),
      });
      expect(told.status).toBe(200);
      expect((await get<SharedHistory>('shared/said')).books).toMatchObject([{ stars: 5 }]);
      const starsNow = async () => (await opinionsOf()).books.find((each) => each.key === key)?.stars;
      expect(await starsNow()).toBe(5);

      // A phone has only whole ones, which says nothing against a half.
      await keep({ key, isOut: false, stars: 4.5 });
      const whole = { format: 'said', name: '', buys: false, based: (await now()).said, books: said.map((each) => ({ ...each, stars: 5 })) };
      expect((await ask('PUT', 'shared/said', whole)).status).toBe(200);
      expect(await starsNow()).toBe(4.5);
    });

    it('may be half a one, as a site has them', async () => {
      const emma = await keyOfBook('Emma', 'Jane Austen');
      expect(await keep({ key: emma, isOut: true, stars: 0.5 })).toMatchObject([{ key: emma, stars: 0.5, isOut: true }]);
      expect((await ask('PUT', 'shared/opinions', { books: [{ key: emma, isOut: false, stars: 0 }] })).status).toBe(400);
    });

    it('are taken back from every copy in the library', async () => {
      const [first] = await world.db.select().from(books).where(eq(books.id, owned));
      const rest = { ...first, id: undefined };
      const [copy] = await world.db
        .insert(books)
        .values({ ...rest, folderPath: randomUUID() })
        .returning();
      try {
        await world.db.insert(bookMetadata).values({ bookId: copy.id, title: 'A Book of the Library' });
        await world.app.get(LinksService, { strict: false }).everyMinute();
        for (const bookId of [owned, copy.id]) await world.db.insert(userBookRatings).values({ userId: reader.id, bookId, rating: 3 });
        const key = await keyOfBook('A Book of the Library', '');
        expect(await keep({ key, isOut: false, stars: 5 })).toMatchObject([{ stars: 5 }]);
        expect(await keep({ key, isOut: false })).toEqual([{ key, isOut: false }]);
      } finally {
        await world.db.delete(books).where(eq(books.id, copy.id));
      }
    });

    it('take a book out of the taste, and bring it back', async () => {
      const dune = await keyOfBook('Dune', 'Frank Herbert');
      const out = async () => (await get<KeptOutBooks>('taste/kept-out')).books.map(({ title }) => title);
      expect(await keep({ key: dune, isOut: true })).toMatchObject([{ key: dune, isOut: true }]);
      expect(await out()).toEqual(['Dune']);
      expect(await keep({ key: dune, isOut: false })).toEqual([{ key: dune, isOut: false }]);
      expect(await out()).toEqual([]);
    });

    it('leave what else was said of a book', async () => {
      const dune = await keyOfBook('Dune', 'Frank Herbert');
      await mark(dune, 'Want');
      await keep({ key: dune, isOut: false, stars: 5 });
      const shown = await get<{ book: ShownBook }>(`website/books/${dune}`);
      expect(shown.book.mark).toBe('Want');
    });

    it('pass over a book that there is no more', async () => {
      expect(await keep({ key: 'w999999', isOut: true, stars: 5 })).toEqual([]);
    });
  });

  it('has the same taste on both', async () => {
    await ask('PUT', 'taste', { words: 'Quiet', likes: [{ kind: 'Genre', name: 'Fantasy' }], never: [], popular: 3 });
    expect((await now()).taste).toEqual({ words: 'Quiet', likes: [{ kind: 'Genre', name: 'Fantasy' }], never: [], popular: 3 });
    // The website knows its genres by ids, and shows them in the reader's language.
    expect(await get<MyTaste>('taste')).toMatchObject({ words: 'Quiet', likes: [{ kind: 'Genre', name: 'fantasy' }], popular: 3 });
  });

  it('tells the website how Home on the phone is arranged', async () => {
    const home = () => get<HomeArrangement & { onPhone?: string[] }>('home');
    expect((await home()).onPhone).toBeUndefined();
    await ask('PUT', 'shared/home', { parts: ['Pick', 'Saved', 'Continue', 'Pick', 'Of a newer app'] });
    // What only a phone has is left out.
    expect((await home()).onPhone).toEqual(['Pick', 'Continue']);
    await ask('PUT', 'home', { parts: ['Week'] });
    expect(await home()).toMatchObject({ parts: ['Week'], onPhone: ['Pick', 'Continue'] });
  });

  it('forgets who was deleted', async () => {
    await now();
    await keep({ key: await keyOfBook('Emma', 'Jane Austen'), isOut: false, stars: 4 });
    await world.db.delete(users).where(eq(users.id, reader.id));
    await world.app.get(SharedService, { strict: false }).forgetDeleted();
    for (const table of ['shares', 'stars']) {
      const { rows } = await world.db.execute(sql`select 1 from bookduet_own.${sql.identifier(table)} where user_id = ${reader.id}`);
      expect(rows).toEqual([]);
    }
  });
});
