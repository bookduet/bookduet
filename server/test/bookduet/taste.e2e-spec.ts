import { eq } from 'drizzle-orm';

import type { KnownBook, Row, Suggestions } from '../../src/bookduet/advice/messages';
import { works } from '../../src/bookduet/db/schema';
import { InfoRepository } from '../../src/bookduet/info/info.repository';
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

describe('Suggestions', () => {
  let world: World;
  const keys = new Map<string, string>();

  /** A book that a site told of before. */
  const tell = async (title: string, { author = `Author of ${title}`, language = 'en', series, text, rated = ALL_RATED, ...more }: Told = {}) => {
    const told = {
      ...{ id: title, names: [{ title, author, language }], language, ...more },
      ...{ series: series && { name: series[0], number: series[1] }, text: text ? { language, text } : null },
    };
    const id = await world.app.get(WorksService, { strict: false }).take('openlibrary', told);
    const [value, ratings] = rated;
    await world.app.get(InfoRepository, { strict: false }).tell(id, 'openlibrary', '', { ...told, value, ratings }, 2);
    keys.set(title, keyOf(id));
  };
  const read = (title: string, more: object = { stars: 5 }, author = `Author of ${title}`) => ({ book: { title, author }, ...more });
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
    for (const wrong of [{ country: 'Britain' }, { taste: { popular: 4 } }, { taste: { past: [{ stars: 5 }] } }, { taste: null }, { among: 'mine' }])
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
    const all = allIn(await suggested({ past, hidden, likes: ['Horror'] }));
    expect([...all].filter((title) => title.startsWith('Fantasy'))).toEqual(['Fantasy Six']);
    expect(all).toContain('Horror One');

    const less = [...allIn(await suggested({ past, never: ['Horror', 'Dan Song'], words: 'Good books, no crime.' }))];
    expect(less).toContain('Fantasy Five');
    expect(less.filter((title) => /Horror|Crime|Dragon/.test(title))).toEqual([]);
    expect(allIn(await suggested({ past, never: ['Song'] }))).not.toContain('Dragon Song');
    expect(allIn(await suggested({ past, never: ['dragon'] }))).not.toContain('Dragon Song');
    expect(allIn(await suggested({ past }))).toContain('Dragon Song');
  });

  it('tells which books that wait can be heard, but not of what the reader left out', async () => {
    const past = [read('Dragon Song', {}, 'Dan Song')];
    expect(titles(row(await suggested({ past }), 'NowAsAudio')?.books)).toEqual(['Dragon Song']);
    expect(row(await suggested({ past, never: ['dragon'] }), 'NowAsAudio')).toBeUndefined();
  });

  it('takes a hidden book for no sign of taste', async () => {
    const past = [read('Horror One'), read('Fantasy One')];
    const rows = await suggested({ past, hidden: [keys.get('Horror One')] });
    expect(rows.flatMap((each) => (each.about ? [each.about.toLowerCase()] : [])).filter((about) => about.includes('horror'))).toEqual([]);
  });

  it('suggests of a series what comes next', async () => {
    const saga = async (taste: object) => [...allIn(await suggested(taste))].filter((title) => title.startsWith('Saga'));
    expect(await saga({ likes: ['Ann Saga'] })).toEqual(['Saga 1']);
    expect(await saga({ past: [read('Saga 1', { stars: 4 }, 'Ann Saga')] })).toEqual(['Saga 2']);
    expect(await saga({ likes: ['Ann Saga'], past: [read('Saga 1', {}, 'Ann Saga')] })).toEqual([]);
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
    const rows = await suggested({ past: [read('Fantasy One'), read('Fantasy Three', { finished: true })], never: ['Horror'] }, { among });
    expect(titles(row(rows, 'Pick')?.books).slice(0, 1)).toEqual(['FANTASY TWO (epub)']);
    expect([...allIn(rows)].sort()).toEqual(['A book no site knows', 'Crime One', 'Dragon Song', 'FANTASY TWO (epub)', 'Немецкая One']);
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
