import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { SchedulerRegistry } from '@nestjs/schedule';
import { eq, sql } from 'drizzle-orm';
import { randomUUID } from 'node:crypto';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { inspect } from 'node:util';

import type { MadeBook } from '@bookorbit/types';

import { madeBooks } from '../../src/bookduet/db/schema';
import { MadeRepository } from '../../src/bookduet/made/made.repository';
import { MadeService } from '../../src/bookduet/made/made.service';
import { bookNameOf, keyOf } from '../../src/bookduet/made/names';
import { Said } from '../../src/bookduet/voices/said';
import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import * as library from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { fakeEngine } from './fake-engine';
import { sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

const NOON = new Date('2027-01-01T12:00:00');
const NIGHT = new Date('2027-01-01T03:00:00');

describe('Books that are read aloud ahead', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let config: { engineUrl?: string };
  let service: MadeService;

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    engine = await fakeEngine();
    config = world.app.get(voicesConfig.KEY, { strict: false });
    service = world.app.get(MadeService, { strict: false });
    // The tests say when a minute is over.
    for (const job of world.app.get(SchedulerRegistry, { strict: false }).getCronJobs().values()) void job.stop();
  }, 60_000);

  beforeEach(() => {
    config.engineUrl = engine.url;
    Object.assign(engine.how, { only: null, isBroken: false, isMute: false, crashesOn: null, waits: null });
    engine.asked.length = 0;
    vi.spyOn(service, 'isNight').mockImplementation(() => now === NIGHT);
    now = NOON;
  });
  let now = NOON;

  afterEach(async () => {
    engine.how.waits = null;
    await world.db.delete(madeBooks);
    await settled();
  });

  afterAll(async () => {
    await world?.close();
    await engine?.close();
  });

  /** Until nothing is being made. */
  const settled = () => vi.waitFor(() => expect(service['busy']).toBe(false), 10_000);
  const book = (...chapters: string[][]) => ({
    ...(sample('made.request') as object),
    chapters: chapters.map((sentences) => ({ sentences })),
  });
  const ask = (key: string, body: object, token?: string) => world.ask('PUT', `made/${key}`, body, token);
  const books = async (token?: string) => ((await world.ask('GET', 'made', undefined, token)).body as { books: MadeBook[] }).books;
  const states = async () => (await books()).map(({ key, state, chapters }) => [key, state, chapters.map(({ made }) => made)]);
  const remove = (key: string, token = world.adminToken) =>
    world.app.inject({ method: 'DELETE', url: `/api/v1/bookduet/made/${key}`, headers: { authorization: `Bearer ${token}` } });

  it('are made from the first sentence to the last, and told of as the app expects', async () => {
    expect(wrongIn(sample('made.request'), 'Make')).toEqual([]);
    expect(await ask('one', sample('made.request') as object)).toEqual({ status: 204, body: null });
    await settled();
    expect(engine.asked.map(({ input }) => input)).toEqual(['For my brother.', 'Prologue', 'It began to rain.', 'Nobody had expected that.']);
    const answer = await world.ask('GET', 'made');
    expect(wrongIn(answer.body, 'Made')).toEqual([]);
    expect(answer.body).toEqual(sample('made'));
    // What the app then asks for is there.
    engine.asked.length = 0;
    const paragraph = ['It began to rain.', 'Nobody had expected that.'];
    expect((await say(paragraph[0], { paragraph, at: 0 })).statusCode).toBe(200);
    expect((await say(paragraph[1], { paragraph, at: 1 })).statusCode).toBe(200);
    expect(engine.asked).toEqual([]);
    expect((await world.ask('GET', 'made/one/chapters/1')).body).toMatchObject({ paragraphs: [1, 2] });
    expect((await world.ask('GET', 'made/one/chapters/0')).body).not.toHaveProperty('paragraphs');
  });

  it('are made again in paragraphs when an older app did not tell of them', async () => {
    const chapters = [{ sentences: ['Early.', 'He left.'] }];
    await ask('old', { ...book(), chapters });
    await settled();
    engine.asked.length = 0;
    const told = { ...book(), chapters: [{ ...chapters[0], paragraphs: [2] }] };
    for (const wrong of [[-1, 3], ['2'], [0.5]])
      expect((await ask('old', { ...book(), chapters: [{ ...chapters[0], paragraphs: wrong }] })).status).toBe(400);
    expect((await ask('old', told)).status).toBe(204);
    await settled();
    expect(await states()).toEqual([['old', 'Ready', [2]]]);
    await say('Early.', { paragraph: chapters[0].sentences, at: 0 });
    // The pause behind the last one alone is as it was.
    expect(engine.asked.map(({ input }) => input)).toEqual(['Early.', 'He left.']);
  });

  it('have all their sound also when somebody tells of other paragraphs', async () => {
    const sentences = ['Snow fell.', 'It stayed.'];
    const told = (...paragraphs: number[]) => ({ ...book(), chapters: [{ sentences, ...(paragraphs.length ? { paragraphs } : {}) }] });
    const hear = async (...all: [string, object][]) => {
      await settled();
      expect(await states()).toEqual([['a', 'Ready', [2]]]);
      engine.asked.length = 0;
      for (const [text, more] of all) expect((await say(text, more)).statusCode).toBe(200);
      expect(engine.asked).toEqual([]);
    };
    await ask('a', told());
    await ask('a', told(2));
    await hear([sentences[0], { paragraph: sentences, at: 0 }], [sentences[1], { paragraph: sentences, at: 1 }]);

    await ask('a', told(1, 1));
    await hear([sentences[0], { paragraph: [sentences[0]], at: 0, next: sentences[1] }], [sentences[1], { paragraph: [sentences[1]], at: 0 }]);
    // Nobody believes what can't be true.
    await ask('a', told(5));
    await hear();
  });

  it('keep what they share with another one of the same title that is removed', async () => {
    await ask('a', book(['Before.', 'Shared.']));
    await ask('b', book(['Shared.', 'After.']));
    await settled();
    expect((await remove('a')).statusCode).toBe(204);
    await settled();
    expect(await states()).toEqual([['b', 'Ready', [2]]]);
    engine.asked.length = 0;
    await say('Shared.');
    expect(engine.asked).toEqual([]);
  });

  const say = (text: string, more: object = {}) =>
    world.app.inject({
      method: 'POST',
      url: '/api/v1/bookduet/voices/arthur/say',
      headers: { authorization: `Bearer ${world.adminToken}` },
      payload: { text, ...more },
    });

  it('come one after the other, and stop when the reader says so', async () => {
    let goOn = () => {};
    engine.how.waits = (input) => (input === 'Two.' ? new Promise<void>((done) => (goOn = done)) : undefined);
    await ask('a', book(['One.', 'Two.', 'Three.']));
    await ask('b', book(['Four.']));
    await vi.waitFor(async () =>
      expect(await states()).toEqual([
        ['a', 'Making', [1]],
        ['b', 'Waiting', [0]],
      ]),
    );
    // What somebody listens to now isn't kept waiting by it.
    expect((await say('Now.')).statusCode).toBe(200);

    expect((await world.ask('POST', 'made/a/stop')).status).toBe(204);
    goOn();
    await settled();
    expect(await states()).toEqual([
      ['a', 'Stopped', [1]],
      ['b', 'Ready', [1]],
    ]);

    // It goes on where it was.
    engine.asked.length = 0;
    engine.how.waits = null;
    await ask('a', book(['One.', 'Two.', 'Three.']));
    await settled();
    expect(await states()).toEqual([
      ['a', 'Ready', [3]],
      ['b', 'Ready', [1]],
    ]);
    expect(engine.asked.map(({ input }) => input)).toEqual(['Three.']);
  });

  describe('of the library', () => {
    let folder: { libraryId: number; libraryFolderId: number };
    let path: string;

    beforeAll(async () => {
      path = await mkdtemp(join(tmpdir(), 'made-'));
      folder = await seedLibrary(world.db, { rootPath: path, mode: 'book_per_file' });
    });
    afterAll(async () => {
      // Other tests count the books that there are.
      await world.db.delete(library.libraries).where(eq(library.libraries.id, folder.libraryId));
      await rm(path, { recursive: true });
    });

    const put = async (files: Record<string, string | Buffer>, title: string | null = 'Метель', language = 'ru') => {
      const [book] = await world.db
        .insert(library.books)
        .values({ ...folder, folderPath: randomUUID(), status: 'present' })
        .returning();
      await world.db.insert(library.bookMetadata).values({ bookId: book.id, title, language });
      for (const [at, name] of ['Александр Пушкин', 'Иван Белкин'].entries()) {
        await world.db.insert(library.authors).values({ name }).onConflictDoNothing();
        const author = (await world.db.select().from(library.authors)).find((one) => one.name === name)!;
        await world.db.insert(library.bookAuthors).values({ bookId: book.id, authorId: author.id, displayOrder: at });
      }
      for (const [format, text] of Object.entries(files)) {
        const absolutePath = join(path, `${randomUUID()}.${format}`);
        await writeFile(absolutePath, text);
        const { libraryFolderId } = folder;
        await world.db.insert(library.bookFiles).values({ bookId: book.id, libraryFolderId, absolutePath, format, ino: BigInt(book.id) });
      }
      return book.id;
    };
    const fb2 = (body: string) => `<FictionBook><body><section><title><p>Глава</p></title>${body}</section></body></FictionBook>`;
    const add = (bookId: number, more: object = {}, token?: string) =>
      world.ask('POST', 'made', { bookId, voice: 'anna', atNight: false, ...more }, token);

    it('are taken apart as the app does it, and can be listened to here', async () => {
      const id = await put({ pdf: 'no', fb2: fb2('<p>Мело. Весь месяц.</p>') });
      const added = await add(id);
      await settled();
      const [book] = await books();
      expect(added).toEqual({ status: 200, body: { key: book.key } });
      expect(book).toMatchObject({ title: 'Метель', author: 'Александр Пушкин, Иван Белкин', voice: 'anna', state: 'Ready' });
      expect(book.key).toBe(keyOf('anna', [{ title: 'Глава', sentences: ['Глава', 'Мело.', 'Весь месяц.'] }]));
      expect(await world.ask('GET', `made/${book.key}/chapters/0`)).toEqual({
        status: 200,
        body: { book: bookNameOf('Метель', 'Александр Пушкин, Иван Белкин'), sentences: ['Глава', 'Мело.', 'Весь месяц.'], paragraphs: [1, 2] },
      });
      expect((await world.ask('GET', `made/${book.key}/chapters/1`)).status).toBe(404);
      const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
      expect((await world.ask('GET', `made/${book.key}/chapters/0`, undefined, accessToken)).status).toBe(404);
    });

    it('are read from the file that the app takes, when there are two', async () => {
      const id = await put({ fb2: fb2('<p>Второй.</p>') });
      const { libraryFolderId } = folder;
      const absolutePath = join(path, `${randomUUID()}.fb2`);
      await writeFile(absolutePath, fb2('<p>Первый.</p>'));
      await world.db.update(library.bookFiles).set({ sortOrder: 2 }).where(eq(library.bookFiles.bookId, id));
      await world.db
        .insert(library.bookFiles)
        .values({ bookId: id, libraryFolderId, absolutePath, format: 'fb2', ino: BigInt(id) + 1_000_000n, sortOrder: 1 });
      await add(id);
      await settled();
      const [{ key }] = await books();
      expect(key).toBe(keyOf('anna', [{ title: 'Глава', sentences: ['Глава', 'Первый.'] }]));
    });

    it.each(['azw3', 'mobi'])('are read from a Kindle file: %s', async (format) => {
      const kindle = await readFile(join(__dirname, `../../../android/bookduet/test-resources/samples/alice.${format}`));
      await add(await put({ pdf: 'no', [format]: kindle }, 'Alice', 'en'), { atNight: true });
      const [{ key, chapters }] = await books();
      expect(chapters.map(({ title }) => title)).toEqual(['Down the Rabbit-Hole', 'The Pool of Tears', 'A Caucus-Race and a Long Tale']);
      const { sentences } = (await world.ask('GET', `made/${key}/chapters/0`)).body as { sentences: string[] };
      expect(sentences[0]).toBe('Down the Rabbit-Hole');
    });

    it('wait for the night when they are to', async () => {
      await add(await put({ fb2: fb2('<p>Ночь.</p>') }), { atNight: true });
      expect(await books()).toMatchObject([{ state: 'Waiting', atNight: true }]);
    });

    it('are refused with a reason when no voice can read them', async () => {
      const why = async (files: Record<string, string>) => {
        const { status, body } = await add(await put(files));
        expect(status).toBe(422);
        return (body as { errorCode: string }).errorCode;
      };
      expect(await why({ pdf: 'no' })).toBe('format');
      expect(await why({ epub: 'PK\u0003\u0004 and no more' })).toBe('damaged');
      expect(await why({ fb2: '<FictionBook><body><section><image/></section></body></FictionBook>' })).toBe('pictures');
      expect(await books()).toEqual([]);
    });

    it('are only for those who may see them, with a voice that there is', async () => {
      const id = await put({ fb2: fb2('<p>Да.</p>') });
      const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
      expect((await add(id, {}, accessToken)).status).toBe(404);
      expect((await add(id, { voice: 'nobody' })).status).toBe(404);
      expect((await add(2 ** 31 - 1)).status).toBe(404);
      expect((await add(0)).status).toBe(400);
    });
  });

  it('go on without their text being sent again', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await ask('a', { ...book(['Go on.']), atNight: true });
    await world.ask('POST', 'made/a/stop');
    expect((await world.ask('POST', 'made/a/go', undefined, accessToken)).status).toBe(404);
    expect(await states()).toEqual([['a', 'Stopped', [0]]]);
    now = NIGHT;
    expect((await world.ask('POST', 'made/a/go')).status).toBe(204);
    await settled();
    expect(await states()).toEqual([['a', 'Ready', [1]]]);
    // Nothing happens to one that is ready. By day it would be seen waiting.
    now = NOON;
    await world.ask('POST', 'made/a/go');
    expect(await states()).toEqual([['a', 'Ready', [1]]]);
  });

  it('are told of as they stand among those of all readers', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    const told = async (token?: string) => (await books(token)).map(({ key, atNight, isNext }) => [key, atNight, !!isNext]);
    let goOn = () => {};
    engine.how.waits = () => new Promise<void>((done) => (goOn = done));
    await ask('a', book(['First in the queue.']));
    await vi.waitFor(async () => expect((await books())[0].state).toBe('Making'));
    await ask('late', { ...book(['Later in the queue.']), atNight: true });
    await ask('theirs', book(['Second in the queue.']), accessToken);
    await ask('b', book(['Last in the queue.']));
    const none = ['a', false, false];
    expect(await told()).toEqual([none, ['late', true, false], ['b', false, false]]);
    expect(await told(accessToken)).toEqual([['theirs', false, true]]);
    now = NIGHT;
    expect(await told()).toEqual([none, ['late', false, true], ['b', false, false]]);
    now = NOON;
    engine.how.waits = null;
    goOn();
    await settled();
  });

  it('wait for the night when they are to', async () => {
    await ask('late', { ...book(['In the dark.']), atNight: true });
    await settled();
    expect(await states()).toEqual([['late', 'Waiting', [0]]]);
    now = NIGHT;
    await service.everyMinute();
    expect(await states()).toEqual([['late', 'Ready', [1]]]);
  });

  it('wait for an engine that is away, and go on without a sentence it cannot say', async () => {
    config.engineUrl = 'http://127.0.0.1:9';
    await ask('a', book(['Is anybody there?', 'Hello?']));
    await settled();
    expect(await states()).toEqual([['a', 'Waiting', [0]]]);
    config.engineUrl = engine.url;
    engine.how.isBroken = true;
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Waiting', [0]]]);
    engine.how.only = 'Hello?';
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Ready', [2]]]);
  });

  it('go on without a sentence that the engine never survives', async () => {
    engine.how.crashesOn = 'Boom.';
    await ask('a', book(['One.', 'Boom.', 'Two.']));
    await settled();
    expect(await states()).toEqual([['a', 'Waiting', [1]]]);
    // An engine that is away is no fault of the sentence.
    config.engineUrl = 'http://127.0.0.1:9';
    for (let minute = 0; minute < 5; minute++) await service.everyMinute();
    config.engineUrl = engine.url;
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Waiting', [1]]]);
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Ready', [3]]]);
  });

  it('go on without a sentence that the engine answers with nothing', async () => {
    Object.assign(engine.how, { isMute: true, only: 'Silence.' });
    await ask('a', book(['Silence.']));
    await settled();
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Waiting', [0]]]);
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Ready', [1]]]);
  });

  it('wait while the server cannot keep their sound', async () => {
    const keep = vi.spyOn(world.app.get(Said, { strict: false }), 'keep').mockRejectedValue(new Error('ENOSPC'));
    await ask('a', book(['No room for this.']));
    await settled();
    for (let minute = 0; minute < 5; minute++) await service.everyMinute();
    expect(await states()).toEqual([['a', 'Waiting', [0]]]);
    keep.mockRestore();
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Ready', [1]]]);
  });

  it('wait while the server is started without an engine', async () => {
    await ask('a', { ...book(['No engine for this.']), atNight: true });
    config.engineUrl = undefined;
    now = NIGHT;
    await service.everyMinute();
    expect(await states()).toEqual([['a', 'Waiting', [0]]]);
  });

  it('can be put off to the night on the way', async () => {
    let goOn = () => {};
    engine.how.waits = (input) => (input === 'Before noon.' ? new Promise<void>((done) => (goOn = done)) : undefined);
    await ask('a', book(['Before noon.', 'After noon.']));
    await vi.waitFor(() => expect(engine.asked).toHaveLength(1));
    await ask('a', { ...book(['Before noon.', 'After noon.']), atNight: true });
    goOn();
    await settled();
    expect(await states()).toEqual([['a', 'Waiting', [1]]]);
  });

  it('may have characters in them that no text should have, and never end up in the log', async () => {
    expect((await ask('a', { ...book(['One\u0000two.']), title: 'A\u0000B' })).status).toBe(204);
    await settled();
    expect(engine.asked.map(({ input }) => input)).toEqual(['One two.']);
    const problem = await world.app
      .get(MadeRepository, { strict: false })
      .ask({ userId: 1, key: 'b', title: 'A secret', author: '', voice: 'arthur', atNight: false, chapters: [], texts: [['Secret\u0000']] })
      .catch((error: Error) => error);
    expect(inspect(problem)).toContain('Could not be kept');
    expect(inspect(problem)).not.toMatch(/secret/i);
  });

  it('take their sound with them, unless another reader has the same', async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await ask('same', book(['Once.']));
    await ask('same', book(['Once.']), accessToken);
    await settled();
    expect(await books(accessToken)).toHaveLength(1);
    engine.asked.length = 0;

    expect((await remove('same')).statusCode).toBe(204);
    expect(await books()).toEqual([]);
    await say('Once.');
    expect(engine.asked).toEqual([]);

    expect((await remove('same', accessToken)).statusCode).toBe(204);
    await say('Once.');
    expect(engine.asked).toHaveLength(1);

    engine.asked.length = 0;
    await ask('same', book(['Only then.']), accessToken);
    await settled();
    await world.db.execute(sql`delete from public.users where id = ${userId}`);
    await service.everyDay();
    expect(await world.db.select({ key: madeBooks.key }).from(madeBooks)).toEqual([]);
    await say('Only then.');
    expect(engine.asked).toHaveLength(2);
  });

  it('leave nothing behind when they are taken away on the way', async () => {
    let goOn = () => {};
    engine.how.waits = (input) => (input === 'Half.' ? new Promise<void>((done) => (goOn = done)) : undefined);
    await ask('a', book(['Half.', 'Rest.']));
    await vi.waitFor(() => expect(engine.asked).toHaveLength(1));
    const removed = remove('a');
    await vi.waitFor(async () => expect(await books()).toEqual([]));
    goOn();
    expect((await removed).statusCode).toBe(204);
    await settled();
    engine.how.waits = null;
    await say('Half.');
    expect(engine.asked.map(({ input }) => input)).toEqual(['Half.', 'Half.']);
  });

  it('are refused when nobody could read them', async () => {
    expect((await ask('x', { ...book(['Hello.']), voice: 'nobody' })).status).toBe(404);
    for (const chapters of [[], [[]].map(() => ['']), [['x'.repeat(1001)]]]) expect((await ask('x', book(...chapters))).status).toBe(400);
    expect((await ask('x', book(['Hello.']), '')).status).toBe(401);
    expect(await books()).toEqual([]);
  });

  it('may be as long as the longest book', async () => {
    const chapters = Array.from({ length: 100 }, (_, at) => Array.from({ length: 1000 }, (_, no) => `${at} ${no} `.padEnd(100, 'word ')));
    expect((await ask('long', { ...book(...chapters), atNight: true })).status).toBe(204);
  });
});
