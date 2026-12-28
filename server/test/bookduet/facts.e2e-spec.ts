import { randomUUID } from 'node:crypto';
import { eq, sql } from 'drizzle-orm';

import { migrateBookduet } from '../../src/bookduet/db/migrate';
import { authors, choices, facts, works } from '../../src/bookduet/db/schema';
import { InfoService } from '../../src/bookduet/info/info.service';
import { authorScore, scoreOf, worthOf } from '../../src/bookduet/score/score';
import { WorksRepository } from '../../src/bookduet/works/works.repository';
import { WorksService } from '../../src/bookduet/works/works.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import type { KnownBook, Matches, ScoreDetails, Scores, Sites } from '../../src/bookduet/advice/messages';
import { createWorld, type World } from './world';

const GUARD = { title: 'Белая гвардия', author: 'Михаил Булгаков', language: 'ru' };
const GUNS = { title: 'The Guns of Avalon', author: 'Roger Zelazny', language: 'en' };

describe("The server's facts about books", () => {
  let world: World;

  const scores = async (books: object[], token?: string) => ((await world.ask('POST', 'scores', { books }, token)).body as Scores).scores;
  const score = async (book: object, token?: string) => (await world.ask('POST', 'score', book, token)).body as ScoreDetails;
  const books = async (path: string) => ((await world.ask('GET', encodeURI(path))).body as { books: KnownBook[] }).books;
  const someone = async () => (await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext)).accessToken;
  const hosts = () => new Set(world.asked.map((address) => new URL(address).host));

  beforeAll(async () => {
    world = await createWorld();
  }, 60_000);

  afterAll(() => world?.close());

  it('needs a login', async () => {
    const questions = {
      GET: ['search', 'best', 'authors', 'author', 'series', 'bestsellers', 'sources', 'library'],
      POST: ['scores', 'score', 'sites', 'about', 'offers', 'match'],
      PUT: ['sources/kobo', 'library'],
    };
    for (const method of ['GET', 'POST', 'PUT'] as const)
      for (const path of questions[method]) expect((await world.ask(method, path, method === 'GET' ? undefined : {}, '')).status).toBe(401);
  });

  it('refuses what it cannot read', async () => {
    expect((await world.ask('POST', 'scores', { books: [{ title: 'x' }] })).status).toBe(400);
    expect((await world.ask('GET', 'bestsellers?country=Britain')).status).toBe(400);
    expect((await world.ask('GET', 'best?order=worst')).status).toBe(400);
    expect((await world.ask('PUT', 'sources/nowhere', { on: true })).status).toBe(404);
    expect((await world.ask('POST', 'score', { title: 'Zzz', author: 'Nobody' })).status).toBe(404);
  });

  it('answers many books at once from what it has, and asks the sites that allow it afterwards', async () => {
    // Nobody asked for the last one before, so no site has said anything yet.
    expect((await scores([GUARD, GUNS, { title: 'No such book', author: 'Nobody' }]))[2]).toBeNull();
    await world.fileRead('openlibrary');
    await vi.waitFor(async () => expect(await scores([GUARD, GUNS])).not.toContain(null), 10_000);
    expect(await scores([GUARD])).toEqual([{ key: expect.stringMatching(/^w\d+$/) as string, score: 4.27, ratings: 3100 }]);
    for (const host of ['www.goodreads.com', 'www.livelib.ru', 'www.amazon.co.uk', 'api.audible.co.uk', 'books.yandex.ru'])
      expect(hosts()).not.toContain(host);
  });

  it('says which books are still being looked up, and looks nothing up when asked not to', async () => {
    const ask = async (body: object) => (await world.ask('POST', 'scores', body)).body as Scores;
    const book = { title: 'Never heard of', author: 'Nobody Known' };
    // Sites may still be asked about the other one, for the test before.
    const askedAboutIt = () => world.asked.filter((address) => address.includes('Never'));
    expect(await ask({ books: [GUARD, book], look: false })).toMatchObject({ scores: [{ ratings: 3100 }, null], looking: [] });
    expect(askedAboutIt()).toEqual([]);
    expect(await ask({ books: [GUARD, book] })).toMatchObject({ looking: [1], settled: [0] });
    await vi.waitFor(async () => expect(await ask({ books: [GUARD, book] })).toMatchObject({ looking: [], settled: [0, 1] }), 10_000);
    expect(askedAboutIt().map((address) => new URL(address).host)).toContain('api.fantlab.ru');
  });

  it('says which books of a history are still being looked up, and knows them once they are', async () => {
    const { 'openlibrary.org': library } = world.sites;
    const titles = ['Alder', 'Birch', 'Cedar', 'Dogwood', 'Elder', 'Fir', 'Gorse'];
    const books = [...titles.map((title) => ({ title: `The ${title} Song: Now a major motion picture`, author: 'Hugh Wood' })), GUARD];
    const none = { title: 'The Weed Song', author: 'Hugh Wood' };
    world.sites['openlibrary.org'] = ({ searchParams }) => ({
      docs: titles.flatMap((title, at) =>
        searchParams.get('q')?.includes(title) ? [{ key: `/works/OL70${at}W`, title: `The ${title} Song`, author_name: ['Hugh Wood'] }] : [],
      ),
    });
    const match = async () => ((await world.ask('POST', 'match', { books: [...books, none] })).body as Matches).matches;
    const first = await match();
    expect(first.map((each) => each.waiting)).toEqual([...titles.map(() => true), undefined, true]);
    expect(first[0]).toEqual({ sure: false, waiting: true });
    await vi.waitFor(async () => expect((await match()).filter((each) => each.waiting)).toEqual([]), 10_000);
    const last = await match();
    expect(last.slice(0, 7).map((each) => [each.book?.title, each.sure])).toEqual(titles.map((title) => [`The ${title} Song`, true]));
    expect(last[8]).toEqual({ sure: false });
    world.sites['openlibrary.org'] = library;
  });

  it('says why a book has no rating, and asks again when told to', async () => {
    const { 'openlibrary.org': library, 'api.fantlab.ru': fantlab } = world.sites;
    const doc = { key: '/works/OL310W', title: 'The Quiet Academy', author_name: ['Nathan Green'] };
    world.sites['openlibrary.org'] = () => ({ docs: [doc] });
    const book = { title: 'The Quiet Academy (The Towers Book Ten)', author: 'Nathan Green' };
    const replies = async (again?: boolean) => {
      const { sites } = (await world.ask('POST', 'sites', { book, again })).body as Sites;
      return Object.fromEntries(sites.map(({ id, reply }) => [id, reply]));
    };
    expect(await replies()).toMatchObject({ openlibrary: 'NotYet', fantlab: 'NotYet', hardcover: 'SignIn', goodreads: 'Off' });
    expect((await world.ask('POST', 'score', book)).status).toBe(404);
    expect(await replies()).toMatchObject({ openlibrary: 'Unrated', fantlab: 'Missing' });
    // Since then somebody added it to FantLab.
    world.sites['api.fantlab.ru'] = ({ pathname }) =>
      pathname === '/search-works'
        ? [{ work_id: 77, name: 'The Quiet Academy', all_autor_name: 'Nathan Green', name_eng: 'novel' }]
        : { work_id: 77, work_name_orig: 'The Quiet Academy', authors: [{ type: 'autor', name: 'Nathan Green' }], rating: { rating: 8, voters: 12 } };
    expect(await replies()).toMatchObject({ fantlab: 'Missing' });
    expect(await replies(true)).toMatchObject({ openlibrary: 'Unrated', fantlab: 'Rated' });
    Object.assign(world.sites, { 'openlibrary.org': library, 'api.fantlab.ru': fantlab });
  });

  it('asks a site that needs consent about books in lists when the reader wants that too', async () => {
    const [one, other] = [await someone(), await someone()];
    const asked = () => world.asked.filter((address) => address.includes('goodreads')).length;
    const book = { title: 'Life of Pi', author: 'Yann Martel' };
    await world.ask('PUT', 'sources/goodreads', { on: true }, one);
    await world.ask('PUT', 'sources/goodreads', { on: true, lists: true }, other);
    world.asked.length = 0;
    await scores([book], one);
    await vi.waitFor(async () => expect(((await world.ask('POST', 'scores', { books: [book] }, one)).body as Scores).looking).toEqual([]), 10_000);
    expect(asked()).toBe(0);
    await scores([book], other);
    await vi.waitFor(() => expect(asked()).toBe(1));
  });

  it('is no longer looking when a site broke down, but says of no book that nobody rated it, and asks nobody whom the reader has just turned off', async () => {
    const { 'api.fantlab.ru': fantlab, 'www.goodreads.com': goodreads } = world.sites;
    const mine = await someone();
    const looking = async (book: object) => {
      const { looking, settled } = (await world.ask('POST', 'scores', { books: [book] }, mine)).body as Scores;
      expect(settled).toEqual([]);
      return looking;
    };
    const count = (host: string) => world.asked.filter((address) => address.includes(host)).length;
    world.asked.length = 0;
    world.sites['api.fantlab.ru'] = () => new Response('', { status: 500 });
    const broken = { title: 'A site breaks over it', author: 'Nobody Knows' };
    expect(await looking(broken)).toEqual([0]);
    await vi.waitFor(async () => expect(await looking(broken)).toEqual([]), 10_000);
    expect(count('fantlab')).toBe(1);
    // All that work in the background are kept busy, so what comes after them waits.
    let goOn = () => {};
    const held = new Promise<void>((go) => (goOn = go));
    world.sites['api.fantlab.ru'] = async (address, init) => held.then(() => fantlab(address, init));
    world.sites['www.goodreads.com'] = () => [];
    await world.ask('PUT', 'sources/goodreads', { on: true, lists: true }, mine);
    const many = Array.from({ length: 12 }, (_, at) => ({ title: `One of ${'abcdefghijkl'[at]} many`, author: 'Nobody Knows' }));
    await world.ask('POST', 'scores', { books: many }, mine);
    await world.ask('PUT', 'sources/goodreads', { on: false }, mine);
    goOn();
    await vi.waitFor(() => expect(count('goodreads')).toBeGreaterThan(0), 10_000);
    await new Promise((later) => setTimeout(later, 300));
    expect(count('goodreads')).toBeLessThanOrEqual(6);
    Object.assign(world.sites, { 'api.fantlab.ru': fantlab, 'www.goodreads.com': goodreads });
  });

  it('knows a book by its translation, its spelling, its number and its key', async () => {
    const [{ key }] = (await scores([GUNS])) as { key: string }[];
    const same = [
      { title: 'Ружья Авалона', author: 'Роджер Желязны' },
      { title: 'Guns of Avalon', author: 'Zelazny, Roger' },
      { title: 'GUNS OF AVALON (Amber, Book 2)', author: 'Roger Zelazny' },
      { title: 'anything', author: 'at all', key },
    ];
    expect((await scores(same)).map((each) => each?.key)).toEqual(same.map(() => key));
    const [{ key: guard }] = (await scores([GUARD])) as { key: string }[];
    expect((await scores([{ title: 'Belaya gvardiya', author: 'Mikhail Bulgakov' }]))[0]?.key).toBe(guard);
    expect((await scores([{ title: 'The Guns of Avalon', author: 'Somebody Else' }]))[0]).toBeNull();
  });

  it('makes one work of two when a site shows they are the same, and both keys go on working', async () => {
    const [mine, theirs] = await world.db
      .insert(works)
      .values([
        { title: 'Nine Princes', author: 'R. Zelazny' },
        { title: 'Nine Princes in Amber', author: 'Roger Zelazny', known: true },
      ])
      .returning({ id: works.id });
    const service = world.app.get(WorksService, { strict: false });
    const told = { id: 'x1', names: [{ title: 'Nine Princes in Amber', author: 'Roger Zelazny' }] };
    await service.told(theirs.id, 'test', told);
    expect(await service.told(mine.id, 'test', told)).toBe(mine.id);
    const both = await service.get([mine.id, theirs.id]);
    expect([both.get(mine.id)!.id, both.get(theirs.id)!.id]).toEqual([mine.id, mine.id]);
  });

  it('asks a site that needs consent only for the reader who gave it', async () => {
    const [one, other] = [await someone(), await someone()];
    await world.ask('PUT', 'sources/goodreads', { on: true }, one);
    const mine = await score(GUARD, one);
    expect(mine.sources.map((source) => source.id)).toContain('goodreads');
    const theirs = await score(GUARD, other);
    expect(theirs.sources.map((source) => source.id)).not.toContain('goodreads');
    expect(theirs.ratings).toBeLessThan(mine.ratings);
    await world.ask('PUT', 'sources/goodreads', { on: false }, one);
    expect((await score(GUARD, one)).score).toBe(theirs.score);
  });

  it('says how the score is made, and the sum is right', async () => {
    const { sources, ...shown } = await score(GUARD);
    expect(sources.map(({ id, value, outOf, ratings }) => [id, value, outOf, ratings])).toEqual([
      ['fantlab', 8.7, 10, 3000],
      ['openlibrary', 4.1, 5, 100],
    ]);
    expect(shown).toMatchObject({ ratings: 3100, typical: 4, narrations: [] });
    // FantLab: (8.7 − 7.87) ÷ 0.56 = 1.482 above, weight 0.56² ÷ (1.7² ÷ 3000 + 0.25²) = 4.942
    // Open Library: (4.1 − 4) ÷ 0.3 = 0.333 above, weight 0.8 × 0.3² ÷ (1.1² ÷ 100 + 0.1²) = 3.258
    // 4 + 0.3 × (4.942 × 1.482 + 3.258 × 0.333) ÷ (1 + 4.942 + 3.258) = 4.27
    expect(shown.score).toBeCloseTo(4.27, 2);
  });

  it("keeps a reader's key encrypted and never says it again", async () => {
    const reader = await someone();
    const secret = `token-${randomUUID()}`;
    expect((await world.ask('PUT', 'sources/hardcover', { token: secret }, reader)).status).toBe(204);
    const said = await world.ask('GET', 'sources', undefined, reader);
    expect(said.body).toMatchObject({ sources: expect.arrayContaining([expect.objectContaining({ id: 'hardcover', signedIn: true })]) as unknown[] });
    expect(JSON.stringify(said.body)).not.toContain(secret);
    const rows = await world.db.select().from(choices).where(eq(choices.source, 'hardcover'));
    expect(rows.at(-1)!.token).toBeTruthy();
    expect(JSON.stringify(rows)).not.toContain(secret);
    await world.ask('PUT', 'sources/hardcover', { token: '' }, reader);
    expect(JSON.stringify((await world.ask('GET', 'sources', undefined, reader)).body)).not.toContain('signedIn');
  });

  it('has bestsellers and shops of the country, and says nothing where there are none', async () => {
    expect((await world.ask('GET', 'bestsellers?country=RU')).body).toEqual({ lists: [] });
    const offers = async (country: string) => JSON.stringify((await world.ask('POST', 'offers', { book: GUNS, country })).body);
    expect(await offers('RU')).toContain('www.litres.ru');
    expect(await offers('GB')).not.toContain('www.litres.ru');
    expect(await offers('DE')).toContain('www.amazon.de');
  });

  it('gives the best books by genre, language, number and site', async () => {
    for (const path of ['author?name=Roger Zelazny', 'author?name=Виктор Пелевин']) await books(path);
    await vi.waitFor(async () => expect((await books('author?name=Roger Zelazny')).filter((book) => book.series)).toHaveLength(4), 10_000);
    // The lists are kept for ten minutes, so each question here is a new one.
    const fantasy = await books('best?genre=Фэнтези&languages=en&atLeast=1');
    expect(fantasy.map((book) => book.author)).toEqual(Array(4).fill('Roger Zelazny'));
    const russian = await books('best?genre=Fantasy&languages=ru&atLeast=2');
    expect(russian.length).toBeGreaterThan(0);
    expect(russian.map((book) => book.language)).toEqual(russian.map(() => 'ru'));
    expect(await books('best?genre=Nonsense')).toEqual([]);
    expect((await books('best?atLeast=6000&from=fantlab')).every((book) => book.ratings! >= 6000)).toBe(true);
    const shown = await books('series?name=Хроники Амбера&author=Роджер Желязны');
    expect(shown.map((book) => [book.title, book.series, book.number])).toEqual([
      ['Девять принцев Амбера', 'Хроники Амбера', 1],
      ['Ружья Авалона', 'Хроники Амбера', 2],
      ['Знак Единорога', 'Хроники Амбера', 3],
      ['Владения Хаоса', 'Хроники Амбера', 4],
    ]);
  });

  it('asks nobody again while what they said is fresh', async () => {
    await score(GUARD);
    const before = world.asked.length;
    await score(GUARD);
    await scores([GUARD, GUNS]);
    await new Promise((done) => setTimeout(done, 100));
    expect(world.asked.slice(before)).toEqual([]);
  });

  it('goes on with what it has when every site is silent', async () => {
    const info = world.app.get(InfoService, { strict: false });
    await world.db.update(facts).set({ at: new Date(0) });
    const sites = (info as unknown as { sites: object }).sites;
    const web = Reflect.get(sites, 'web') as unknown;
    Object.assign(sites, { web: () => Promise.reject(new TypeError('no network')) });
    try {
      expect((await score(GUARD)).score).toBeCloseTo(4.27, 2);
      expect((await world.ask('GET', 'search?text=anything new')).status).toBe(200);
    } finally {
      Object.assign(sites, { web });
    }
  });
});

describe('The lists over all books', () => {
  let world: World;
  const COUNT = 20_000;
  const books = async (path: string) => ((await world.ask('GET', path)).body as { books: KnownBook[] }).books;

  beforeAll(async () => {
    world = await createWorld();
    // Its books come first, so that nothing is added while the lists are compared.
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    await world.db.execute(sql`truncate bookduet_own.works cascade`);
    await world.db.execute(sql`select setseed(0.42)`);
    await world.db.execute(sql`
      insert into bookduet_own.works (known, title, author, language, languages, genres)
      select true, 'Book ' || n, 'Author ' || n % 900, l, array[l], array[(array['fantasy', 'crime', 'history'])[1 + n % 3]]
      from (select n, (array['en', 'ru'])[1 + n % 2] as l from generate_series(1, ${COUNT}::int) n) x`);
    await world.db.execute(sql`
      insert into bookduet_own.facts (work_id, source, country, value, out_of, ratings, readers, depth)
      select w.id, s.source, '', round((s.usual + (random() - 0.5) * s.usual * 0.4)::numeric, 2), s.out_of, ratings, ratings * 3, 1
      from bookduet_own.works w cross join (values ('openlibrary', 4.0, 5), ('fantlab', 7.9, 10), ('goodreads', 4.0, 5)) s (source, usual, out_of)
      cross join lateral (select 1 + floor(random() ^ 4 * 5000)::int + w.id * 0 as ratings) r where random() < 0.6`);
    await world.db.execute(sql`analyze`);
  }, 60_000);

  afterAll(() => world?.close());

  it('puts books in the order the sums of a single book give', async () => {
    const { body } = await world.ask('GET', 'best?order=highest&atLeast=50');
    const shown = (body as { books: KnownBook[]; count: number }).books;
    expect(shown).toHaveLength(100);
    const all = new Map<number, Parameters<typeof scoreOf>[0][number][]>();
    for (const { workId, source, value, outOf, ratings } of await world.db.select().from(facts))
      if (source !== 'goodreads') all.set(workId, [...(all.get(workId) ?? []), { source, value: value!, outOf: outOf!, ratings }]);
    const ranked = [...all].flatMap(([id, marks]) => ({ key: `w${id}`, ...scoreOf(marks)! })).filter((each) => each.ratings >= 100);
    // The highest score of fewer than 100 people says little, whatever was asked for.
    expect((body as { count: number }).count).toBe(ranked.length);
    const right = ranked.sort((a, b) => b.above - a.above).slice(0, 100);
    expect(shown.map((book) => book.score)).toEqual(right.map((each) => each.score));
    // The database counts with the same precision but adds in another order.
    expect(shown.slice(0, 20).map((book) => book.key)).toEqual(right.slice(0, 20).map((each) => each.key));
    // The next piece begins where this one ended.
    const next = await world.ask('GET', 'best?order=highest&atLeast=50&skip=90');
    expect((next.body as { books: KnownBook[] }).books.slice(0, 10).map((book) => book.key)).toEqual(shown.slice(90).map((book) => book.key));
  });

  it('puts loved books and their authors in the order of the same sums', async () => {
    const rows = await world.db.select().from(facts).innerJoin(works, eq(works.id, facts.workId));
    const counted = rows.filter((row) => row.facts.source !== 'goodreads');
    const byWork = new Map<number, typeof rows>();
    for (const row of counted) byWork.set(row.works.id, [...(byWork.get(row.works.id) ?? []), row]);
    const scored = [...byWork.values()].map((of) => {
      const score = scoreOf(of.map(({ facts: { source, value, outOf, ratings } }) => ({ source, value: value!, outOf: outOf!, ratings })))!;
      const order = worthOf(score);
      return { ...score, order, key: `w${of[0].works.id}` };
    });
    const loved = (await books('best')).slice(0, 20).map((book) => book.key);
    expect(loved).toEqual(
      scored
        .sort((a, b) => b.order - a.order || Number(a.key.slice(1)) - Number(b.key.slice(1)))
        .slice(0, 20)
        .map((each) => each.key),
    );
    const [first] = (
      await world.db
        .select()
        .from(works)
        .where(eq(works.id, Number(loved[0].slice(1))))
    ).map((work) => work.author);
    const [author] = await world.db.insert(authors).values({ name: first }).returning();
    await world.db.update(works).set({ authorId: author.id }).where(eq(works.author, first));
    const wrote = new Set((await world.db.select().from(works).where(eq(works.author, first))).map((work) => `w${work.id}`));
    const own = scored.filter((each) => wrote.has(each.key));
    const right = authorScore(own.map((each) => each.above));
    const ratings = own.reduce((sum, each) => sum + each.ratings, 0);
    expect((await world.ask('GET', 'authors')).body).toEqual({ authors: [{ name: first, books: wrote.size, score: right, ratings }] });
  });

  it('is quick over many books', async () => {
    const names = Array.from({ length: 1000 }, (_, at) => ({ title: `Book ${at + 1}`, author: `Author ${(at + 1) % 900}` }));
    await world.db.execute(sql`
      insert into bookduet_own.work_names (work_id, key, title, author) select id, lower(title), title, author from bookduet_own.works on conflict do nothing`);
    const took = async (ask: () => Promise<unknown>) => {
      const startedAt = Date.now();
      await ask();
      return Date.now() - startedAt;
    };
    expect(await took(() => world.ask('POST', 'scores', { books: names }))).toBeLessThan(2000);
    const unheard = names.map(({ author }, at) => ({ title: `Unheard of ${at}`, author }));
    const first = await took(() => world.ask('POST', 'scores', { books: unheard }));
    expect(first).toBeLessThan(5000);
    expect(await took(() => world.ask('GET', 'best?order=gems&genre=fantasy'))).toBeLessThan(2000);
    expect(await took(() => world.ask('GET', 'authors'))).toBeLessThan(2000);
    // One letter is in most titles, more of them than fit in the memory a database gives one question.
    const search = () =>
      world.db.transaction(async (tx) => {
        await tx.execute(sql`set local work_mem = '64kB'`);
        expect(await new WorksRepository(tx as never).search([{ key: 'b' }], [1], ['en'], 50)).toHaveLength(50);
      });
    expect(await took(search)).toBeLessThan(1000);
  });

  it('hides no table of BookOrbit from a database user called bookduet', async () => {
    const { rows } = await world.db.execute(sql`
      select tablename as name from pg_tables
      where schemaname = 'public' and to_regclass(quote_ident(tablename)) <> to_regclass('public.' || quote_ident(tablename))`);
    expect(rows).toEqual([]);
  });

  it('brings a database up to date once, in a journal of its own, and leaves what is there', async () => {
    const applied = async (table: string) => (await world.db.execute(sql.raw(`select count(*)::int as n from ${table}`))).rows[0].n;
    const theirs = await applied('drizzle.__drizzle_migrations');
    const [ours, books] = [await applied('drizzle.bookduet_migrations'), await applied('bookduet_own.works')];
    await migrateBookduet(world.db as never);
    expect([await applied('drizzle.bookduet_migrations'), await applied('bookduet_own.works')]).toEqual([ours, books]);
    await world.db.execute(sql`drop schema bookduet_own cascade`);
    await world.db.execute(sql`drop table drizzle.bookduet_migrations`);
    await migrateBookduet(world.db as never);
    expect([await applied('drizzle.bookduet_migrations'), await applied('bookduet_own.works')]).toEqual([ours, 0]);
    expect(await applied('drizzle.__drizzle_migrations')).toBe(theirs);
  });
});
