import { createHash } from 'node:crypto';

import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { SchedulerRegistry } from '@nestjs/schedule';
import { eq } from 'drizzle-orm';

import type { MadeBook, WordsToCheck } from '@bookorbit/types';

import { MadeService } from '../../src/bookduet/made/made.service';
import { stresses } from '../../src/bookduet/db/schema';
import { stressesConfig } from '../../src/bookduet/stresses/stresses.config';
import { StressesService } from '../../src/bookduet/stresses/stresses.service';
import { placed } from '../../src/bookduet/voices/told';
import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import { VoicesService } from '../../src/bookduet/voices/voices.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { fakeEngine } from './fake-engine';
import { fakeJudge } from './fake-judge';
import { sample } from './messages';
import { createWorld, type World } from './world';

const A = '\u0301';
const digestOf = (text: string) => createHash('sha256').update(text).digest('hex');
const CASTLE = 'Старый замок стоял на горе.';
const HANDS = 'Он взял письмо в руки.';
const ALL = 'Все молчали.';
const TWICE = 'Все ушли, и все молчали.';

describe('Russian words with two readings', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let judge: Awaited<ReturnType<typeof fakeJudge>>;
  let config: { judgeUrl?: string };
  let service: MadeService;

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    [engine, judge] = await Promise.all([fakeEngine(), fakeJudge()]);
    Object.assign(world.app.get(voicesConfig.KEY, { strict: false }), { engineUrl: engine.url });
    config = world.app.get(stressesConfig.KEY, { strict: false });
    service = world.app.get(MadeService, { strict: false });
    for (const job of world.app.get(SchedulerRegistry, { strict: false }).getCronJobs().values()) void job.stop();
    // Sure of the castle and the hill, and of nothing else.
    judge.how.means = (_, word, meanings) => {
      const sure = meanings.findIndex((one) => /^(дворец|возвышенность)/.test(one));
      return ['замок', 'горе'].includes(word) ? sure : null;
    };
  }, 60_000);

  afterAll(async () => {
    await world?.close();
    await Promise.all([engine?.close(), judge?.close()]);
  });

  const settled = () => vi.waitFor(() => expect(service['busy']).toBe(false), 10_000);
  const said = () => engine.asked.splice(0).map(({ input }) => input);
  const make = (key: string, voice: string, ...sentences: string[]) =>
    world.ask('PUT', `made/${key}`, { ...(sample('made.request') as object), voice, chapters: [{ sentences: ['Глава.'] }, { sentences }] });
  const wordsOf = async (key: string) => (await world.ask('GET', `made/${key}/words`)).body as WordsToCheck;
  const say = (text: string) =>
    world.app.inject({
      ...{ method: 'POST', url: '/api/v1/bookduet/voices/anna/say', payload: { text } },
      headers: { authorization: `Bearer ${world.adminToken}` },
    });
  const books = async () => ((await world.ask('GET', 'made')).body as { books: MadeBook[] }).books;
  const states = async () => (await books()).map(({ state }) => state);

  it('are said as the voice likes while nobody can be asked', async () => {
    await make('book', 'anna', CASTLE, HANDS, ALL);
    await settled();
    // But for what grammar settles.
    expect(said()).toEqual(['Глава', 'Старый замок стоял на горе', 'Он взял письмо в р+уки', 'Все молчали']);
    expect(await wordsOf('book')).toMatchObject({ settled: 1, words: [] });
    expect((await books())[0]).not.toHaveProperty('hasWords');
  });

  it('are said as they are meant once somebody can, also in a book that was ready', async () => {
    config.judgeUrl = judge.url;
    await service.everyMinute();
    expect(said()).toEqual([`Старый з+амок стоял на гор+е`]);
    expect(await states()).toEqual(['Ready']);
    const asked = judge.asked.length;
    await service.everyMinute();
    expect([judge.asked.length, said()]).toEqual([asked, []]);
  });

  it('are shown to the reader where nobody is sure, who settles them where they stand', async () => {
    const all = { chapter: 1, sentence: 2, at: 0, word: 'Все', text: ALL, readings: [`все${A}`, 'всё'] };
    expect(await wordsOf('book')).toMatchObject({ settled: 3, words: [all] });

    const { chapter, sentence, at } = all;
    expect(await world.ask('PUT', 'made/book/words', { chapter, sentence, at, said: `все${A}` })).toMatchObject({ status: 204 });
    await settled();
    expect(said()).toEqual(['Вс+е молчали']);
    expect(await wordsOf('book')).toMatchObject({ settled: 3, words: [{ ...all, said: `все${A}` }] });
    expect(await states()).toEqual(['Ready']);
  });

  it('are said as they are meant in every book with that sentence', async () => {
    config.judgeUrl = undefined;
    await make('other', 'dmitry', 'Новый замок.');
    await settled();
    config.judgeUrl = judge.url;
    await say('Новый замок.');
    expect(said()).toEqual(['Глава', 'Новый замок', 'Новый з+амок']);
    await service.everyMinute();
    expect(said()).toEqual(['Новый з+амок']);
    await world.ask('DELETE', 'made/other');
  });

  it('are remembered also where only some of a sentence was settled before', async () => {
    const text = 'Белый замок стоял на горе.';
    await world.db.insert(stresses).values({ sentence: digestOf(text), told: [{ at: 6, said: `замо${A}к`, byReader: true }] });
    const service = world.app.get(StressesService, { strict: false });
    const told = await service.ask(text);
    expect(told?.map(({ said }) => said)).toEqual([`замо${A}к`, `горе${A}`]);
    expect(await service.known([text])).toEqual([told]);
    // What grammar settles isn't kept, so that a better rule is heard everywhere.
    const both = 'Белый замок и в руки.';
    await service.ask(both);
    const [kept] = await world.db
      .select()
      .from(stresses)
      .where(eq(stresses.sentence, digestOf(both)));
    expect(kept.told.map(({ at }) => at)).toEqual([6]);
  });

  it('are both settled when two readers settle them at once', async () => {
    await make('twice', 'anna', TWICE);
    await settled();
    const settle = (at: number, said: string) => world.ask('PUT', 'made/twice/words', { chapter: 1, sentence: 0, at, said });
    await Promise.all([settle(0, `все${A}`), settle(12, 'всё')]);
    await settled();
    expect((await wordsOf('twice')).words.map(({ said }) => said)).toEqual([`все${A}`, 'всё']);
    await world.ask('DELETE', 'made/twice');
    // What the books share is made again for the one that stays.
    await settled();
    engine.asked.length = 0;
  });

  it('are settled only by a reader of the book, and only as they can be read', async () => {
    const word = { chapter: 1, sentence: 2, at: 0, said: `все${A}` };
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext, 'stresses-other');
    expect(await world.ask('GET', 'made/book/words', undefined, accessToken)).toMatchObject({ status: 404 });
    expect(await world.ask('PUT', 'made/book/words', word, accessToken)).toMatchObject({ status: 404 });
    for (const wrong of [{ said: 'совсем' }, { at: 1 }, { sentence: 9 }, { chapter: 7 }])
      expect(await world.ask('PUT', 'made/book/words', { ...word, ...wrong })).toMatchObject({ status: 404 });
    for (const wrong of [{ at: -1 }, { at: 2 ** 40 }, { said: 5 }])
      expect(await world.ask('PUT', 'made/book/words', { ...word, ...wrong })).toMatchObject({ status: 400 });
  });

  it('are said as they are meant to whoever listens, who does not wait for long', async () => {
    await say('Вот и замок.');
    expect(said()).toEqual(['Вот и з+амок']);

    let answer = () => undefined as void;
    judge.how.waits = () => new Promise((done) => (answer = done));
    await say('Там замок.');
    expect(said()).toEqual(['Там замок']);
    await say('Там замок и белые стены.');
    expect(said()).toEqual(['Там замок и белые ст+ены']);
    judge.how.waits = null;
    answer();
    await vi.waitFor(async () => {
      await say('Там замок.');
      expect(said()).toEqual(['Там з+амок']);
    });
  });

  it('are in a book with all its sound when somebody tells of its paragraphs while it is made', async () => {
    const sentences = ['Один замок.', 'Он сел.', 'Другой замок.', 'Она ушла.'];
    const grown = (more: object) =>
      world.ask('PUT', 'made/grown', { ...(sample('made.request') as object), voice: 'anna', chapters: [{ sentences, ...more }] });
    let answer = () => undefined as void;
    judge.how.waits = () => new Promise((done) => (answer = done));
    const before = judge.asked.length;
    await grown({});
    await vi.waitFor(() => expect(judge.asked.length).toBeGreaterThan(before));
    expect((await grown({ paragraphs: [2, 2] })).status).toBe(204);
    judge.how.waits = null;
    answer();
    await settled();
    expect((await books()).find(({ key }) => key === 'grown')).toMatchObject({ state: 'Ready' });
    const told = placed(sentences, [2, 2]);
    expect(await world.app.get(VoicesService, { strict: false }).kept('anna', told)).toEqual([true, true, true, true]);
    await world.ask('DELETE', 'made/grown');
    await settled();
    engine.asked.length = 0;
  });

  it('are nothing that an English voice is asked about', async () => {
    const before = judge.asked.length;
    await make('english', 'sam', CASTLE);
    await settled();
    expect(said()).toEqual(['Глава.', CASTLE]);
    expect(judge.asked).toHaveLength(before);
    expect(await wordsOf('english')).toMatchObject({ settled: 0, words: [] });
    expect((await books()).map(({ hasWords }) => hasWords)).toEqual([true, undefined]);
  });
});
