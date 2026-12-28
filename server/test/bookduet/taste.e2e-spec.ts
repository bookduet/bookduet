import { eq, inArray } from 'drizzle-orm';

import type { KnownBook, Row, Suggestions } from '../../src/bookduet/advice/messages';
import { authorNames, authors, works } from '../../src/bookduet/db/schema';
import { InfoRepository } from '../../src/bookduet/info/info.repository';
import { authorKey, titleKey } from '../../src/bookduet/works/names';
import { keyOf } from '../../src/bookduet/works/work';
import { WorksService } from '../../src/bookduet/works/works.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { createWorld, type World } from './world';

interface Told {
  author?: string;
  genres?: string[];
  language?: string;
  series?: [string, number];
  text?: string;
  year?: number;
  pages?: number;
  audio?: boolean;
  /** The average and how many, on Open Library. */
  rated?: [number, number];
}

const ALL_RATED: [number, number] = [4, 200];
const genre = (name: string) => ({ kind: 'Genre', name });
const author = (name: string) => ({ kind: 'Author', name });
const theme = (name: string) => ({ kind: 'Theme', name });

describe('Suggestions', () => {
  let world: World;
  const keys = new Map<string, string>();

  /** A book that a site told of before. */
  const tell = async (title: string, { author: by = `Author of ${title}`, language = 'en', series, text, rated = ALL_RATED, ...more }: Told = {}) => {
    const told = {
      ...{ id: title, names: [{ title, author: by, language }], language, ...more },
      ...{ series: series && { name: series[0], number: series[1] }, text: text ? { language, text } : null },
    };
    const id = await world.app.get(WorksService, { strict: false }).take('openlibrary', told);
    const [value, ratings] = rated;
    await world.app.get(InfoRepository, { strict: false }).tell(id, 'openlibrary', '', { ...told, value, ratings }, 2);
    keys.set(title, keyOf(id));
  };
  const read = (title: string, more: object = { stars: 5 }, by = `Author of ${title}`) => ({ book: { title, author: by }, ...more });
  const suggested = async (taste: object = {}, more: object = {}, token?: string): Promise<Row[]> => {
    const answer = await world.ask('POST', 'suggestions', { taste, country: 'GB', languages: ['en'], ...more }, token);
    expect(answer.status).toBe(200);
    return (answer.body as Suggestions).rows;
  };
  const row = (rows: Row[], kind: Row['kind']) => rows.find((each) => each.kind === kind);
  const titles = (books: KnownBook[] = []) => books.map((book) => book.title);
  const allIn = (rows: Row[]) => new Set(rows.flatMap((each) => titles(each.books)));

  beforeAll(async () => {
    world = await createWorld();
    await world.ask('GET', 'sources');
    await world.fileRead('openlibrary');
    for (const name of ['One', 'Two', 'Three', 'Four', 'Five', 'Six']) {
      await tell(`Fantasy ${name}`, { genres: ['Fantasy', 'Adventure'], pages: name === 'Two' ? 100 : 400 });
      await tell(`Horror ${name}`, { genres: ['Horror'] });
      await tell(`Crime ${name}`, { genres: ['Crime'], rated: [4.4, 90_000] });
      await tell(`Немецкая ${name}`, { genres: ['Fantasy'], language: 'de', rated: [4.6, 500_000] });
    }
    for (const number of [1, 2, 3]) await tell(`Saga ${number}`, { author: 'Ann Saga', genres: ['Fantasy'], series: ['The Saga', number] });
    await tell('Dragon Song', { author: 'Dan Song', genres: ['Fantasy'], text: 'There be dragons.', audio: true });
    await tell('Fresh', { author: 'Ann Saga', genres: ['Humour'], year: new Date().getFullYear() });
  }, 60_000);

  afterAll(() => world?.close());

  it('needs a login, and refuses what it cannot read', async () => {
    const asked = { taste: {}, country: 'GB', languages: ['en'] };
    expect((await world.ask('POST', 'suggestions', asked, '')).status).toBe(401);
    for (const wrong of [
      { country: 'Britain' },
      { taste: { popular: 4 } },
      { taste: { past: [{ stars: 5 }] } },
      { taste: null },
      { taste: { likes: ['Horror'] } },
      { taste: { never: [{ kind: 'Smell', name: 'Rain' }] } },
      { among: 'mine' },
    ])
      expect((await world.ask('POST', 'suggestions', { ...asked, ...wrong })).status).toBe(400);
  });

  it('starts with what many people love in their languages, and claims no reason', async () => {
    const rows = await suggested();
    expect(titles(row(rows, 'LovedInGenres')?.books).slice(0, 6)).toEqual(expect.arrayContaining(['Crime One', 'Crime Six']));
    expect(row(rows, 'LovedInGenres')).not.toHaveProperty('about');
    expect(rows.filter((each) => each.kind === 'Genre').map((each) => each.about)).toContain('Fantasy');
    expect(row(rows, 'BecauseOf')).toBeUndefined();
    expect(rows.flatMap((each) => each.books).filter((book) => book.because)).toEqual([]);
    expect([...allIn(rows)].filter((title) => title.startsWith('Немецкая'))).toEqual([]);
  });

  it('follows what the reader liked, and says why', async () => {
    const rows = await suggested({ past: [read('Fantasy One', { stars: 5, at: 5 }), read('Saga 1', { finished: true, at: 9 }, 'Ann Saga')] });
    const because = rows.filter((each) => each.kind === 'BecauseOf');
    expect(because.map((each) => [each.id, each.about])).toContainEqual([`because:${keys.get('Fantasy One')}`, 'Fantasy One']);
    expect(because.find((each) => each.about === 'Fantasy One')?.books[0]).toMatchObject({
      because: ['Fantasy One'],
      themes: ['adventure', 'fantasy'],
    });
    const pick = row(rows, 'Pick')!.books;
    expect(pick[0].title).not.toContain('Crime');
    expect(pick.find((book) => book.title === 'Saga 2')).toMatchObject({ because: expect.arrayContaining(['Ann Saga']) as string[], number: 2 });
    expect(row(rows, 'LovedInGenres')?.about).toBe('adventure and fantasy');
    expect(titles(row(rows, 'NewByAuthors')?.books)).toEqual(['Fresh']);
  });

  it('never suggests what the reader read, hid, or wants nothing of', async () => {
    const past = [read('Fantasy One'), read('Fantasy Two', { stars: 1 }), read('Fantasy Three', { finished: true }), read('Fantasy Four', {})];
    const hidden = [keys.get('Fantasy Five')!, 'something of another kind'];
    const all = allIn(await suggested({ past, hidden, likes: [genre('Horror')] }));
    expect([...all].filter((title) => title.startsWith('Fantasy'))).toEqual(['Fantasy Six']);
    expect(all).toContain('Horror One');

    const less = [...allIn(await suggested({ past, never: [genre('Horror'), author('Dan Song')], words: 'Good books, no crime.' }))];
    expect(less).toContain('Fantasy Five');
    expect(less.filter((title) => /Horror|Crime|Dragon/.test(title))).toEqual([]);
    expect(allIn(await suggested({ past, never: [author('Song')] }))).not.toContain('Dragon Song');
    expect(allIn(await suggested({ past, never: [theme('dragon')] }))).not.toContain('Dragon Song');
    expect(allIn(await suggested({ past }))).toContain('Dragon Song');
  });

  it('says which genres it found in the words, so that a title is taken for no mood', async () => {
    const genres = async (words: string) =>
      ((await world.ask('POST', 'suggestions', { taste: { words }, country: 'GB', languages: ['en'] })).body as Suggestions).genres;
    expect(await genres('dune herbert')).toBeUndefined();
    expect(await genres('a horror or a crime, no fantasy')).toEqual(['horror', 'crime']);
    const rows = await suggested({ words: 'a horror or a crime' });
    expect(rows.map((each) => each.id)).toEqual(expect.arrayContaining(['genre:horror', 'genre:crime']));
  });

  it('tells which books that wait can be heard, but not of what the reader left out', async () => {
    const past = [read('Dragon Song', {}, 'Dan Song')];
    expect(titles(row(await suggested({ past }), 'NowAsAudio')?.books)).toEqual(['Dragon Song']);
    expect(row(await suggested({ past, never: [theme('dragon')] }), 'NowAsAudio')).toBeUndefined();
  });

  it('suggests what many rated and liked when that is wanted above all', async () => {
    for (const [title, rated] of [
      ['Evening One', [4.3, 2000]],
      ['Evening Two', [4.2, 1500]],
      ['Evening Three', [4.1, 1100]],
      ['Evening Few', [3.8, 178]],
      ['Evening Unrated', [0, 0]],
    ] as const)
      await tell(title, { genres: ['Humour'], pages: 90, rated: [...rated] });
    await tell('Wonderland', { genres: ['Fantasy', "Children's books"], pages: 90, rated: [4.5, 9000] });
    const among = ['One', 'Two', 'Three', 'Few', 'Unrated'].map((name) => ({ title: `Evening ${name}`, author: `Author of Evening ${name}` }));
    among.push({ title: 'Wonderland', author: 'Author of Wonderland' });
    const short = async (taste: object) => titles(row(await suggested(taste, { among }), 'Short')?.books);
    expect(await short({ popular: 3 })).toEqual(['Evening One', 'Evening Two', 'Evening Three']);
    expect(await short({ popular: 0 })).toEqual(expect.arrayContaining(['Evening Few', 'Evening Unrated']));
    expect(await short({ popular: 3, likes: [genre('Children')] })).toContain('Wonderland');
    const loved = row(await suggested({ popular: 0 }, { among }), 'LovedInGenres')?.books;
    expect(titles(loved)).toEqual(['Evening One', 'Evening Two', 'Evening Three']);
  });

  it('takes a hidden book for no sign of taste', async () => {
    const past = [read('Horror One'), read('Fantasy One')];
    const rows = await suggested({ past, hidden: [keys.get('Horror One')] });
    expect(rows.flatMap((each) => (each.about ? [each.about.toLowerCase()] : [])).filter((about) => about.includes('horror'))).toEqual([]);
  });

  it('suggests of a series what comes next', async () => {
    const saga = async (taste: object) => [...allIn(await suggested(taste))].filter((title) => title.startsWith('Saga'));
    expect(await saga({ likes: [author('Ann Saga')] })).toEqual(['Saga 1']);
    expect(await saga({ past: [read('Saga 1', { stars: 4 }, 'Ann Saga')] })).toEqual(['Saga 2']);
    expect(await saga({ likes: [author('Ann Saga')], past: [read('Saga 1', {}, 'Ann Saga')] })).toEqual([]);
  });

  it('takes a genre, an author and a theme each for what it is', async () => {
    await tell('Abroad', { genres: ['Travel'] });
    await tell('The Clock', { genres: ['Fantasy'], text: 'A story of time travel.' });
    await tell('White Fang', { author: 'Jack London', genres: ['Adventure'], text: 'A wolf in the snow.' });
    await tell('Fog', { genres: ['Crime'], text: 'A story of London in winter.' });
    const among = [read('Abroad'), read('The Clock'), read('White Fang', {}, 'Jack London'), read('Fog')].map(({ book }) => book);
    const left = async (never: object) => [...allIn(await suggested({ never: [never] }, { among }))].sort();
    expect(await left(theme('time travel'))).toEqual(['Abroad', 'Fog', 'White Fang']);
    expect(await left(theme('London'))).toEqual(['Abroad', 'The Clock', 'White Fang']);
    expect(await left(author('London'))).toEqual(['Abroad', 'Fog', 'The Clock']);
    expect(await left(genre('Travel'))).toEqual(['Fog', 'The Clock', 'White Fang']);
    // Nobody is called that.
    expect(await left(author('...'))).toHaveLength(4);
  });

  it('suggests the next of volumes that differ only in brackets', async () => {
    for (const number of [1, 2]) await tell(`Epic (Volume ${number})`, { author: 'Eve Epic', genres: ['Fantasy'], series: ['Epic', number] });
    const all = allIn(await suggested({ past: [read('Epic (Volume 1)', { stars: 5 }, 'Eve Epic')] }));
    expect([...all].filter((title) => title.startsWith('Epic'))).toEqual(['Epic (Volume 2)']);
  });

  it('finds the next volume among a thousand of others', async () => {
    // 25 names that no spelling makes one.
    const names = [...'bdfgl'].flatMap((one) => [...'bdfgl'].map((other) => `Writer Na${one}o${other}`));
    const wrote = await world.db
      .insert(authors)
      .values(names.map((name) => ({ name })))
      .returning();
    await world.db.insert(authorNames).values(wrote.map(({ id, name }) => ({ key: authorKey(name), authorId: id, name, sound: '' })));
    // The first and second volume of 20 series by each.
    const volumes = Array.from({ length: 1000 }, (_, at) => {
      const [{ id, name }, number] = [wrote[at % 25], at < 500 ? 1 : 2];
      const series = `${name} ${Math.floor(at / 25) % 20}`;
      const told = { title: `${series}, ${number}`, author: name, authorId: id, series: { en: series }, seriesKeys: [titleKey(series)], number };
      return { ...told, known: true, language: 'en', languages: ['en'] };
    });
    await world.db.insert(works).values(volumes);
    for (const number of [1, 2, 3, 4, 5])
      await tell(`Quest ${number}`, {
        ...{ author: 'Quentin Quest', genres: ['Poetry'], series: ['Quest', number] },
        // Only the fifth is on a list of the best.
        rated: number === 5 ? [5, 900_000] : [0, 0],
      });
    const past = [1, 2, 3].map((number) => read(`Quest ${number}`, { stars: 3 }, 'Quentin Quest'));
    try {
      const all = allIn(await suggested({ past, likes: names.map(author) }));
      expect([...all].filter((title) => title.startsWith('Quest'))).toEqual(['Quest 4']);
    } finally {
      const ids = wrote.map(({ id }) => id);
      await world.db.delete(works).where(inArray(works.authorId, ids));
      await world.db.delete(authors).where(inArray(authors.id, ids));
    }
  });

  it('takes a later volume for the next one no more when it is all the reader has', async () => {
    const past = [read('Saga 1', { stars: 5 }, 'Ann Saga')];
    const saga = async (...numbers: number[]) => {
      const among = numbers.map((number) => ({ title: `Saga ${number}`, author: 'Ann Saga' }));
      return [...allIn(await suggested({ past }, { among }))];
    };
    expect(await saga(3)).toEqual([]);
    expect(await saga(3, 2)).toEqual(['Saga 2']);
  });

  it('chooses among the books of the reader, called as their app calls them', async () => {
    const among = [
      { title: 'FANTASY TWO (epub)', author: 'Author of Fantasy Two' },
      { title: 'Crime One', author: 'Author of Crime One' },
      { title: 'Horror One', author: 'Author of Horror One' },
      { title: 'Немецкая One', author: 'Author of Немецкая One' },
      { title: 'Fantasy Three', author: 'Author of Fantasy Three' },
      { title: 'Dragon Song', author: 'Dan Song' },
      { title: 'A book no site knows', author: 'Nobody' },
    ];
    const rows = await suggested({ past: [read('Fantasy One'), read('Fantasy Three', { finished: true })], never: [genre('Horror')] }, { among });
    expect(titles(row(rows, 'Pick')?.books).slice(0, 1)).toEqual(['FANTASY TWO (epub)']);
    // In 155,000 books there are many in languages the reader doesn't read.
    expect([...allIn(rows)].sort()).toEqual(['Crime One', 'Dragon Song', 'FANTASY TWO (epub)']);
    const both = await suggested({ popular: 0 }, { among, languages: ['en', 'de'] });
    expect([...allIn(both)]).toEqual(expect.arrayContaining(['Немецкая One', 'A book no site knows']));
    expect(titles(row(rows, 'Short')?.books)).toEqual(['FANTASY TWO (epub)']);
    expect(titles(row(rows, 'NowAsAudio')?.books)).toEqual(['Dragon Song']);
    expect(await suggested({}, { among: [] })).toEqual([]);
  });

  it('says what readers of a site liked too only to who uses that site', async () => {
    const [liked, like] = ['Horror One', 'Немецкая One'].map((title) => Number(keys.get(title)!.slice(1)));
    await world.db
      .update(works)
      .set({ alike: [liked] })
      .where(eq(works.id, like));
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    const alike = async () => {
      const rows = await suggested({ past: [read('Horror One')] }, { languages: ['de'] }, accessToken);
      return rows.flatMap((each) => each.books).filter((book) => book.title === 'Немецкая One' && book.because?.includes('Horror One'));
    };
    expect(await alike()).not.toEqual([]);
    await world.ask('PUT', 'sources/fantlab', { on: false }, accessToken);
    expect(await alike()).toEqual([]);
  });

  it('counts only the sites the reader uses', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    expect((await world.ask('PUT', 'sources/openlibrary', { on: false }, accessToken)).status).toBe(204);
    const rows = await suggested({ past: [read('Crime One')] }, {}, accessToken);
    const scored = rows.flatMap((each) => each.books).filter((book) => book.score);
    // The bestsellers were rated on FantLab, all others only on Open Library.
    expect(titles(scored).filter((title) => title !== 'Nine Princes in Amber')).toEqual([]);
  });
});
