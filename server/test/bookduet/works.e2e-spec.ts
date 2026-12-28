import { count, eq, inArray } from 'drizzle-orm';

import type { About, KnownBook, ScoreDetails } from '../../src/bookduet/advice/messages';
import { facts, works } from '../../src/bookduet/db/schema';
import { InfoService } from '../../src/bookduet/info/info.service';
import { WorksService, type Asked } from '../../src/bookduet/works/works.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, type World } from './world';

describe('Which book is which', () => {
  let world: World;
  let service: WorksService;

  const ids = async (...books: Asked[]) => (await service.of(books)).map((work) => work?.id);
  const someone = async () => (await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext)).accessToken;
  const score = (title: string, author: string, token?: string) => world.ask('POST', 'score', { title, author }, token);

  const backgroundDone = () => vi.waitFor(() => expect((world.app.get(InfoService, { strict: false }) as unknown as { busy: number }).busy).toBe(0));
  /** FantLab with one book under several numbers, each with its own count of ratings. */
  const severalEntries =
    (names: { rusname: string; all_autor_rusname: string }, marks: Record<string, number>, shown = () => Object.keys(marks)) =>
    ({ pathname }: URL) => {
      if (pathname === '/search-works')
        return shown().map((id) => ({ work_id: id, ...names, name_eng: 'novel', midmark_by_weight: [8], markcount: marks[id] }));
      const id = pathname.split('/')[2];
      return {
        work_id: id,
        work_name: names.rusname,
        authors: [{ type: 'autor', name: names.all_autor_rusname }],
        rating: { rating: 8, voters: marks[id] },
      };
    };

  beforeAll(async () => {
    world = await createWorld();
    service = world.app.get(WorksService, { strict: false });
  }, 60_000);

  afterAll(() => world?.close());

  it('keeps all that was known of either when two works turn out to be one', async () => {
    const [mine] = await ids({ title: 'Мастер и Маргарита', author: 'Булгаков М. А.' });
    await world.db.insert(facts).values({ workId: mine!, source: 'openlibrary', depth: 1 });
    const known = await service.take('openlibrary', {
      ...{ id: 'OL1W', names: [{ title: 'The Master and Margarita', author: 'Mikhail Bulgakov', language: 'en' }], languages: ['en', 'fr'] },
      ...{ year: 1967, genres: ['Fantasy'], pages: 480, cover: 'https://covers.test/1.jpg', series: { name: 'Moscow', number: 1 } },
    });
    await world.db.insert(facts).values({ workId: known, source: 'openlibrary', value: 4.2, outOf: 5, ratings: 3000, readers: 9000, depth: 0 });
    await world.db
      .update(works)
      .set({ alike: [known] })
      .where(eq(works.id, known));
    expect(mine).toBeLessThan(known);

    await service.told(known, 'fantlab', { id: '777', names: [{ title: 'The Master and Margarita', author: 'Mikhail Bulgakov' }] });
    const told = { id: '777', names: [{ title: 'Мастер и Маргарита', author: 'Михаил Булгаков', language: 'ru' }], language: 'ru' };
    expect(await service.told(mine!, 'fantlab', told)).toBe(mine);

    const [work] = await service.of([{ title: 'Master and Margarita', author: 'Mikhail Bulgakov' }]);
    expect(work).toMatchObject({ id: mine, known: true, genres: ['fantasy'], year: 1967, pages: 480, cover: 'https://covers.test/1.jpg', number: 1 });
    expect(work).toMatchObject({ series: { en: 'Moscow' }, seriesKeys: ['moscov'], alike: [known] });
    expect(work!.languages.sort()).toEqual(['en', 'fr', 'ru']);
    const kept = await world.db.select().from(facts).where(eq(facts.workId, mine!));
    expect(kept.find((fact) => fact.source === 'openlibrary')).toMatchObject({ value: expect.closeTo(4.2, 3) as number, ratings: 3000 });
    // From here on the sites are asked too, and may add what they know.
    const about = (await world.ask('POST', 'about', { title: 'Мастер и Маргарита', author: 'Михаил Булгаков' })).body as About;
    expect(about.genres).toContain('Фэнтези');
  });

  it('finds a book by its whole title, by its title and author, and in any order', async () => {
    const book = (id: string, title: string, author: string) => service.take('openlibrary', { id, names: [{ title, author, language: 'en' }] });
    const guns = await book('OL71W', 'The Guns of Avalon', 'Roger Zelazny');
    await book('OL72W', 'The Doors of His Face', 'Roger Zelazny');
    await book('OL73W', 'Guns of the Navarone', 'Alistair MacLean');
    const worlds = await book('OL74W', 'The War of the Worlds', 'H. G. Wells');
    const found = async (text: string) => (await service.search(text, [])).works.map((work) => work.id);
    for (const text of ['The Guns of Avalon', 'guns of avalon', 'the guns of avalon zelazny', 'Roger Zelazny Guns', 'Zelazny The Guns of Avalon'])
      expect([text, await found(text)]).toEqual([text, [guns]]);
    for (const text of ['the war of the worlds h. g. wells', 'H.G. Wells The War of the Worlds', 'wells a war'])
      expect([text, await found(text)]).toEqual([text, [worlds]]);
    expect(await found('guns')).toHaveLength(2);
    // One letter is a word like any other when there is nothing else.
    expect(await found('W')).toContain(worlds);
    expect(await found('the a')).toEqual(await found('a'));
    expect(await found('guns lem')).toEqual([]);
  });

  it('takes a short word for what is written, and not for all that is spelt alike', async () => {
    const book = (id: string, title: string, author: string) => service.take('openlibrary', { id, names: [{ title, author, language: 'en' }] });
    const wool = await book('OL81W', 'Wool', 'Hugh Howey');
    const second = await book('OL82W', 'Wool 2', 'Hugh Howey');
    const essays = await book('OL83W', 'Essays by the Sea', 'Virginia Woolf');
    await book('OL84W', 'Bleach, Vol. 1', 'Tite Kubo');
    await book('OL85W', 'The Structure of Scientific Revolutions', 'Thomas Kuhn');
    await book('OL86W', 'Lone Wolf', 'Voltaire Dupont');
    await book('OL89W', 'Волшебный камень', 'Вольфганг Мюллер');
    await book('OL90W', 'The Reward', 'Howard Pyle');
    const { works, authors } = await service.search('Wool', []);
    expect(works.map((work) => work.id).sort()).toEqual([wool, second, essays].sort());
    expect(authors.map((author) => [author.name, author.books])).toEqual([['Virginia Woolf', 1]]);
    expect((await service.search('Howey', [])).authors).toMatchObject([{ name: 'Hugh Howey', books: 2 }]);

    expect((await service.search('war', [])).authors).toEqual([]);
    expect((await service.search('war', [])).works.map((work) => work.title)).not.toContain('The Reward');

    const ill = await book('OL87W', "I'll Be There", 'Holly Goldberg');
    expect((await service.search('i’ll be there', [])).works.map((work) => work.id)).toEqual([ill]);
    // Longer words are found in any spelling.
    const diary = await book('OL88W', "Dostoevsky's Diary", 'Joseph Frank');
    expect((await service.search('Dostoyevsky', [])).works.map((work) => work.id)).toContain(diary);
  });

  it('finds short words in other letters, with accents and in another spelling', async () => {
    const book = (id: string, title: string, author: string) => service.take('openlibrary', { id, names: [{ title, author }] });
    const all = {
      anna: await book('OL91W', 'Анна Каренина', 'Лев Толстой'),
      viy: await book('OL92W', 'Вий', 'Николай Гоголь'),
      clown: await book('OL93W', 'The Clown', 'Heinrich Böll'),
      pi: await book('OL94W', 'Life of Pi', 'Yann Martel'),
    };
    const found = async (text: string) => (await service.search(text, [])).works.map((work) => work.id);
    for (const text of ['Анна', 'Анна Каренина', 'Anna Karenina']) expect([text, await found(text)]).toEqual([text, [all.anna]]);
    for (const text of ['Вий', 'Viy']) expect([text, await found(text)]).toEqual([text, [all.viy]]);
    for (const text of ['Böll', 'Boll']) {
      expect([text, await found(text)]).toEqual([text, [all.clown]]);
      expect(await service.authorCalled(text)).toMatchObject({ name: 'Heinrich Böll', books: 1 });
    }
    expect((await service.search('Jan Martel', [])).authors).toMatchObject([{ name: 'Yann Martel' }]);

    const things = await book('OL97W', 'The God of Small Things', 'Arundhati Roy');
    expect(await found('Рой')).toEqual([things]);
    for (const at of [1, 2]) await book(`OL96${at}W`, `Kidnapped ${at}`, 'Royce Buckingham');
    expect((await service.search('Roy', [])).authors.map((author) => author.name)).toEqual(['Arundhati Roy', 'Royce Buckingham']);
  });

  it('keeps the volumes of a set apart', async () => {
    const volumes = [
      ['War and Peace (Volume 1)', 'War and Peace (Volume 2)', 'Leo Tolstoy'],
      ['Naruto [Vol. 3]', 'Naruto [Vol. 4]', 'Masashi Kishimoto'],
      ['Дозор (том 2)', 'Дозор (том 3)', 'Сергей Лукьяненко'],
    ].flatMap(([one, other, author]) => [one, other].map((title) => ({ title, author })));
    const made = await ids(...volumes);
    expect(new Set(made).size).toBe(6);
    expect(await ids(...volumes)).toEqual(made);
  });

  it('finds the same book again when nobody says who wrote it, and makes none of a title without a letter', async () => {
    const books = [
      { title: 'Scanned report', author: '' },
      { title: 'Ulysses', author: '42' },
      { title: '???', author: 'Somebody' },
      { title: 'Scanned report', author: '' },
    ];
    const [report, ulysses, none, again] = await ids(...books);
    for (let time = 0; time < 2; time++) expect(await ids(...books)).toEqual([report, ulysses, undefined, report]);
    expect(again).toBe(report);
    expect(none).toBeUndefined();
    const titles = books.map((book) => book.title);
    expect(await world.db.select({ n: count() }).from(works).where(inArray(works.title, titles))).toEqual([{ n: 2 }]);
    // Someone's scan isn't surely the book a site knows by that name.
    await service.take('test', { id: 'u', names: [{ title: 'Ulysses', author: 'James Joyce' }] });
    expect((await ids({ title: 'Ulysses', author: '' }))[0]).not.toBe((await ids({ title: 'Ulysses', author: 'James Joyce' }))[0]);
    for (const path of ['scores', 'match'])
      expect((await world.ask('POST', path, { books: [books[2]] })).body).toEqual(
        path === 'scores' ? { scores: [null], looking: [], settled: [] } : { matches: [{ sure: false }] },
      );
    for (const path of ['score', 'about']) expect((await world.ask('POST', path, books[2])).status).toBe(404);
    expect((await world.ask('POST', 'offers', { book: books[2], country: 'GB' })).status).toBe(200);
  });

  it("doesn't let a wrong ISBN in one file make two books one", async () => {
    const isbn = '9780553293357';
    const [dune, foundation, russian] = await ids(
      { title: 'Dune', author: 'Frank Herbert', isbn },
      { title: 'Foundation', author: 'Isaac Asimov', isbn },
      { title: 'Дюна', author: 'Фрэнк Герберт', isbn },
    );
    expect(foundation).not.toBe(dune);
    expect(russian).toBe(dune);
    expect(await ids({ title: 'Foundation', author: 'Isaac Asimov', isbn })).toEqual([foundation]);
    // Open Library finds something else by the number, so it is asked by name.
    world.sites['openlibrary.org'] = ({ searchParams }) => ({
      docs: [searchParams.get('q')?.startsWith('isbn:') ? ['OL90W', 'Foundation', 'Isaac Asimov'] : ['OL91W', 'Emma', 'Jane Austen']].map(
        ([key, title, author]) => ({ key: `/works/${key}`, title, author_name: [author] }),
      ),
    });
    await world.fileRead('openlibrary');
    await world.ask('POST', 'about', { title: 'Emma', author: 'Jane Austen', isbn: '9780141439587' });
    const [emma] = await service.of([{ title: 'Emma', author: 'Jane Austen' }]);
    expect(emma!.ids.find((each) => each.source === 'openlibrary')?.id).toBe('OL91W');
  });

  it("asks Hardcover for one reader when another's key is wrong, and doesn't try that key again", async () => {
    const hits = [
      { document: { id: 1, title: 'Persuasion', author_names: ['Jane Austen'], rating: 4.1, ratings_count: 900 } },
      { document: { id: 2, title: 'Emma', author_names: ['Jane Austen'], rating: 4.0, ratings_count: 800 } },
    ];
    const keys: string[] = [];
    world.sites['api.hardcover.app'] = (_, init) => {
      keys.push((init.headers as Record<string, string>).authorization);
      return keys.at(-1) === 'Bearer good' ? { data: { search: { results: { hits } } } } : new Response('', { status: 401 });
    };
    const [wrong, right] = [await someone(), await someone()];
    await world.ask('PUT', 'sources/hardcover', { token: 'bad' }, wrong);
    await world.ask('PUT', 'sources/hardcover', { token: 'good' }, right);
    for (const title of ['Persuasion', 'Emma', 'Persuasion']) await score(title, 'Jane Austen', wrong);
    expect(keys).toEqual(['Bearer bad']);
    const { sources } = (await score('Persuasion', 'Jane Austen', right)).body as ScoreDetails;
    expect(sources.map((source) => source.id)).toContain('hardcover');
  });

  it('keeps to the entry most have rated when a site has a book several times', async () => {
    const marks: Record<string, number> = { 9001: 1, 9002: 3, 9003: 0, 9004: 2, 9005: 11_900 };
    const names = { rusname: 'Записки покойника', all_autor_rusname: 'Михаил Булгаков' };
    const { 'api.fantlab.ru': usual } = world.sites;
    let shown = Object.keys(marks);
    world.asked.length = 0;
    world.sites['api.fantlab.ru'] = severalEntries(names, marks, () => shown);
    const ratings = async (text: string) => {
      const { books } = (await world.ask('GET', encodeURI(`search?text=${text}&country=GB`))).body as { books: KnownBook[] };
      return books.filter((book) => book.title === names.rusname).map((book) => book.ratings);
    };
    expect(await ratings('записки покойника')).toEqual([11_900]);
    // Another search shows only one that few know.
    shown = ['9001'];
    expect(await ratings('покойника')).toEqual([11_900]);
    // Asked for the book itself, in the background or now, the site is asked about that entry alone.
    const opened = (await score(names.rusname, names.all_autor_rusname)).body as ScoreDetails;
    expect(opened.sources.map((source) => source.ratings)).toEqual([11_900]);
    expect(world.asked.filter((address) => address.includes('api.fantlab.ru/work/'))).toEqual(['https://api.fantlab.ru/work/9005/extended']);
    world.sites['api.fantlab.ru'] = usual;
  });

  it('asks a site once about a book that is opened while the background is still at it', async () => {
    const { 'openlibrary.org': usual } = world.sites;
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    const book = { title: 'Собачье сердце', author: 'Михаил Булгаков' };
    let answer = () => {};
    const slow = new Promise<object>((go) => (answer = () => go({ docs: [] })));
    world.sites['openlibrary.org'] = () => slow;
    const askedOf = (host: string) => world.asked.filter((address) => new URL(address).host === host).length;
    world.asked.length = 0;
    await world.ask('POST', 'scores', { books: [book] });
    // The background asks one site after the other, and the first one is slow.
    await vi.waitFor(() => expect(askedOf('openlibrary.org')).toBe(1));
    expect(askedOf('api.fantlab.ru')).toBe(0);
    const opened = score(book.title, book.author);
    await vi.waitFor(async () => {
      const told = await world.db.select().from(facts).where(eq(facts.source, 'fantlab'));
      const [work] = await service.of([book]);
      expect(told.map((fact) => fact.workId)).toContain(work!.id);
    });
    const once = askedOf('api.fantlab.ru');
    answer();
    await opened;
    await backgroundDone();
    expect(askedOf('api.fantlab.ru')).toBe(once);
    world.sites['openlibrary.org'] = usual;
  });

  it('goes on with the right entry when the site before shows that the book is one we had', async () => {
    const { 'openlibrary.org': library, 'api.fantlab.ru': usual } = world.sites;
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    const names = { rusname: 'Роковые яйца', all_autor_rusname: 'Михаил Булгаков' };
    const had = await service.take('openlibrary', { id: 'OL77W', names: [{ title: 'The Fatal Eggs', author: 'Mikhail Bulgakov', language: 'en' }] });
    const same = { key: '/works/OL77W', title: names.rusname, author_name: [names.all_autor_rusname] };
    // Not in a search, only when asked for the book itself.
    world.sites['openlibrary.org'] = ({ searchParams }) => ({ docs: searchParams.get('q')?.includes('Булгаков') ? [same] : [] });
    world.sites['api.fantlab.ru'] = severalEntries(names, { 9101: 1, 9105: 11_900 });
    world.asked.length = 0;
    await world.ask('GET', encodeURI(`search?text=${names.rusname}&country=GB`));
    await vi.waitFor(async () => expect(await ids({ title: names.rusname, author: names.all_autor_rusname })).toEqual([had]));
    await backgroundDone();
    expect(world.asked.filter((address) => address.includes('api.fantlab.ru/work/'))).toEqual(['https://api.fantlab.ru/work/9105/extended']);
    const { sources } = (await score(names.rusname, names.all_autor_rusname)).body as ScoreDetails;
    expect(sources.map((source) => source.ratings)).toContain(11_900);
    // It doesn't have the book, which is known of the work we had too.
    expect(world.asked.filter((address) => new URL(address).host === 'librivox.org')).toHaveLength(1);
    Object.assign(world.sites, { 'openlibrary.org': library, 'api.fantlab.ru': usual });
  });

  it('waits for a slow site when the others have nothing', async () => {
    const { 'openlibrary.org': usual, 'api.fantlab.ru': others } = world.sites;
    const slow = { key: '/works/OL95W', title: 'Roadside Picnic', author_name: ['Arkady Strugatsky'] };
    world.sites['api.fantlab.ru'] = () => [];
    world.sites['openlibrary.org'] = () => new Promise((answer) => setTimeout(() => answer({ docs: [slow] }), 7000));
    const { books } = (await world.ask('GET', encodeURI('search?text=roadside picnic&country=GB'))).body as { books: KnownBook[] };
    expect(books.map((book) => book.title)).toEqual(['Roadside Picnic']);
    Object.assign(world.sites, { 'openlibrary.org': usual, 'api.fantlab.ru': others });
  }, 20_000);

  it('asks a site that answers with a puzzle once, and not for every book', async () => {
    const puzzled = ['books.yandex.ru', 'www.amazon.co.uk'];
    for (const host of puzzled) world.sites[host] = () => new Response('<html>Are you a robot?</html>');
    const reader = await someone();
    for (const source of ['yandexbooks', 'amazon']) await world.ask('PUT', `sources/${source}`, { on: true }, reader);
    const books = ['9780141439518', '9780141439587', '9780141439600'].map((isbn, at) => ({
      title: `Книга ${'абв'[at]}`,
      author: 'Иван Петров',
      isbn,
    }));
    for (const book of books) await world.ask('POST', 'score', book, reader);
    for (const host of puzzled) expect(world.asked.filter((address) => new URL(address).host === host)).toHaveLength(1);
  });

  it('gives an author the same score in a search as in the list of all', async () => {
    const { books, authors } = (await world.ask('GET', encodeURI('search?text=Bulgakov&country=GB'))).body as {
      books: KnownBook[];
      authors: { name: string; score?: number }[];
    };
    expect(books.map((book) => book.title)).toContain('Мастер и Маргарита');
    const listed = (await world.ask('GET', 'authors')).body as { authors: { name: string; score: number }[] };
    expect(authors[0].score).toBeDefined();
    expect(listed.authors.map((author) => author.score)).toContain(authors[0].score);
  });
});
