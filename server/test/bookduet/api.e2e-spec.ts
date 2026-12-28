import { pathsIn, sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

// The server's answers have the very shape of the samples in docs/bookduet/api, which the app reads.
describe('What the server says to the app', () => {
  let world: World;

  beforeAll(async () => {
    world = await createWorld();
    for (const source of ['goodreads', 'livelib', 'audible', 'yandexbooks'])
      expect(await world.ask('PUT', `sources/${source}`, sample('source.request'))).toEqual({ status: 204, body: null });
    expect((await world.ask('PUT', 'sources/hardcover', { token: 'a key' })).status).toBe(204);
    await world.fileRead('openlibrary');
    await world.fileRead('livelib');
    // What many readers did before: opened books, and looked at an author and the bestsellers.
    for (const path of ['author?name=Roger Zelazny', 'author?name=Виктор Пелевин', 'bestsellers?country=GB']) await world.ask('GET', encodeURI(path));
    for (const title of ['Белая гвардия', 'Черный маг']) await world.ask('POST', 'score', { title, author: 'Михаил Булгаков' });
    for (const title of ['Омон Ра', 'Ампир «В»']) await world.ask('POST', 'score', { title, author: 'Виктор Пелевин' });
    await world.ask('POST', 'score', { title: 'The Courts of Chaos', author: 'Roger Zelazny' });
    await world.ask('POST', 'score', { title: 'Жизнь Пи', author: 'Янн Мартел' });
    const series = encodeURI('series?name=Chronicles of Amber&author=Roger Zelazny');
    await vi.waitFor(async () => expect((await world.ask('GET', series)).body).toMatchObject({ books: { length: 4 } }), 10_000);
  }, 60_000);

  afterAll(() => world?.close());

  it.each([
    ['POST', 'scores', 'Scores', 'scores', 'scores.request'],
    ['POST', 'score', 'ScoreDetails', 'score', 'score.request'],
    ['POST', 'sites', 'Sites', 'sites', 'sites.request'],
    ['GET', 'library', 'Library', 'library'],
    ['POST', 'about', 'About', 'about', 'about.request'],
    ['GET', 'search?text=Пелевин&country=GB&languages=en,ru', 'Found', 'search'],
    ['GET', 'search?text=Пилевин&country=GB&languages=', 'Found', 'search.nothing'],
    ['GET', 'best?genre=fantasy&order=loved&languages=', 'BookList', 'best'],
    ['GET', 'authors', 'Authors', 'authors'],
    ['GET', 'author?name=Виктор Пелевин', 'AuthorBooks', 'author'],
    ['GET', 'series?name=Chronicles of Amber&author=Roger Zelazny', 'SeriesBooks', 'series'],
    ['GET', 'bestsellers?country=GB', 'BookLists', 'bestsellers'],
    ['POST', 'offers', 'Offers', 'offers', 'offers.request'],
    ['POST', 'match', 'Matches', 'match', 'match.request'],
    ['POST', 'suggestions', 'Suggestions', 'suggestions', 'suggestions.request'],
    ['GET', 'sources', 'InfoSources', 'sources'],
  ] as const)('%s %s', async (method, path, type, like, request?: string) => {
    expect(wrongIn(sample(like), type)).toEqual([]);
    const answer = await world.ask(method, encodeURI(path), request && sample(request));
    expect(answer.status).toBe(200);
    expect(wrongIn(answer.body, type)).toEqual([]);
    // Nobody has a lawful way to the prices of the shops in the sample, so every shop is asked for one.
    const priced = path === 'offers' ? await world.ask('POST', path, { ...(sample('offers.request') as object), shops: [] }) : answer;
    const there = pathsIn(priced.body);
    expect([...pathsIn(sample(like))].filter((field) => !there.has(field))).toEqual([]);
  });

  it.each(['search?text=Пелевин&country=GB', 'best?genre=fantasy'])('%s takes a language as any file writes it', async (path) => {
    const plain = await world.ask('GET', encodeURI(`${path}&languages=en,ru`));
    // The last one stands in no list of languages: it is left out, and the books are still found.
    const spelled = await world.ask('GET', encodeURI(`${path}&languages=en-GB,rus,ru_RU,Russian,klingon`));
    expect(spelled.status).toBe(200);
    expect(spelled.body).toEqual(plain.body);
  });

  it('gives the scores of the others though one title has a zero character, as a PDF may', async () => {
    const good = { title: 'Белая гвардия', author: 'Михаил Булгаков', language: 'ru' };
    const plain = await world.ask('POST', 'scores', { books: [good] });
    const answer = await world.ask('POST', 'scores', { books: [good, { title: 'Report\u0000', author: 'No\u0000body' }] });
    expect(answer.status).toBe(200);
    expect((answer.body as { scores: unknown[] }).scores[0]).toEqual((plain.body as { scores: unknown[] }).scores[0]);
  });
});
