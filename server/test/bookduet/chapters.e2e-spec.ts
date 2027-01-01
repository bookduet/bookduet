import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { SchedulerRegistry } from '@nestjs/schedule';

import type { CreatedApiKey, MadeChapter, MadeIndex, MadeTimes } from '@bookorbit/types';

import { madeBooks } from '../../src/bookduet/db/schema';
import { MadeRepository } from '../../src/bookduet/made/made.repository';
import { MadeService } from '../../src/bookduet/made/made.service';
import { lengthOf, skippedIn } from '../../src/bookduet/voices/ogg';
import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import { VoicesService } from '../../src/bookduet/voices/voices.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { fakeEngine } from './fake-engine';
import { pathsIn, sample } from './messages';
import { createWorld, type World } from './world';

// For programs that have no text of the book, such as a speaker in the kitchen: whole chapters, and where each sentence is.
describe('Chapters of a made book', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let service: MadeService;
  let key: string;

  const chapters = [
    { title: 'First', sentences: ['It rained.', 'Nobody had expected that, and nobody minded.'], paragraphs: [2] },
    { title: null, sentences: ['He left.'] },
    { title: 'Last', sentences: ['She stayed.', 'It was late.'] },
  ];

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    engine = await fakeEngine();
    world.app.get(voicesConfig.KEY, { strict: false }).engineUrl = engine.url;
    service = world.app.get(MadeService, { strict: false });
    // The tests say when a minute is over.
    for (const job of world.app.get(SchedulerRegistry, { strict: false }).getCronJobs().values()) void job.stop();
    vi.spyOn(service, 'isNight').mockReturnValue(false);
    const made = await world.app.inject({
      method: 'POST',
      url: '/api/v1/api-keys',
      headers: { authorization: `Bearer ${world.adminToken}` },
      payload: { name: 'Speaker', access: 'read' },
    });
    key = made.json<CreatedApiKey>().token;
  }, 60_000);

  beforeEach(async () => {
    Object.assign(engine.how, { only: null, isBroken: false, waits: null });
    await ask();
  });

  afterEach(async () => {
    await world.db.delete(madeBooks);
    await settled();
  });

  afterAll(async () => {
    await world?.close();
    await engine?.close();
  });

  const settled = () => vi.waitFor(() => expect(service['busy']).toBe(false), 10_000);
  const ask = async (more: object = {}) => {
    const body = { title: 'Rain', author: 'Ann Other', voice: 'arthur', atNight: false, chapters, ...more };
    expect((await world.ask('PUT', 'made/rain', body)).status).toBe(204);
    await settled();
  };
  const get = (path: string, headers: Record<string, string> = {}) =>
    world.app.inject({ method: 'GET', url: `/api/v1/bookduet/made/${path}`, headers: { 'x-api-key': key, ...headers } });
  const index = async () => (await get('rain')).json<MadeIndex>();
  const times = async (chapter: number) => (await get(`rain/chapters/${chapter}/times`)).json<MadeTimes>();
  const whole = async (chapter: number) => (await index()).chapters[chapter] as Extract<MadeChapter, { isWhole: true }>;

  it('are listed in one answer, with how long each is and where it begins', async () => {
    const about = await index();
    expect(about).toMatchObject({ key: 'rain', title: 'Rain', author: 'Ann Other', voice: 'arthur', language: 'en', state: 'Ready' });
    expect(about.chapters.map(({ number, title, isWhole }) => [number, title, isWhole])).toEqual([
      [0, 'First', true],
      [1, undefined, true],
      [2, 'Last', true],
    ]);
    // By the letters before it, of 85.
    expect(about.chapters.map(({ fraction }) => fraction)).toEqual([0, 54 / 85, 62 / 85]);
    expect([...pathsIn(sample('made.index'))].sort()).toEqual([...pathsIn(about)].sort());
  });

  it('are heard as one sound, as long as the list says', async () => {
    const answer = await get('rain/chapters/0/sound');
    const { ms, version } = await whole(0);
    expect(answer.statusCode).toBe(200);
    expect(answer.headers).toMatchObject({
      ...{ 'content-type': 'audio/ogg', 'accept-ranges': 'bytes', etag: `"${version}"` },
      ...{ 'content-length': `${answer.rawPayload.length}`, 'cache-control': 'private, no-cache' },
    });
    expect(ms).toBe(Math.round((lengthOf(answer.rawPayload) - skippedIn(answer.rawPayload)) / 48));
    expect(ms).toBeGreaterThan(1500);
  });

  it('are fetched from any place in them, and not again when they are the same', async () => {
    const all = (await get('rain/chapters/0/sound')).rawPayload;
    const etag = `"${(await whole(0)).version}"`;
    const part = await get('rain/chapters/0/sound', { range: 'bytes=100-199', 'if-range': etag });
    expect([part.statusCode, part.headers['content-range'], part.headers['content-length']]).toEqual([206, `bytes 100-199/${all.length}`, '100']);
    expect(part.rawPayload).toEqual(all.subarray(100, 200));
    expect((await get('rain/chapters/0/sound', { range: 'bytes=-50' })).rawPayload).toEqual(all.subarray(-50));
    const beyond = await get('rain/chapters/0/sound', { range: `bytes=${all.length}-` });
    expect([beyond.statusCode, beyond.headers['content-range']]).toEqual([416, `bytes */${all.length}`]);
    const same = await get('rain/chapters/0/sound', { 'if-none-match': etag });
    expect([same.statusCode, same.rawPayload.length]).toEqual([304, 0]);
    // Of a chapter that has changed all is sent.
    expect((await get('rain/chapters/0/sound', { range: 'bytes=100-199', 'if-range': '"old"' })).statusCode).toBe(200);
  });

  it('tell where each sentence begins, in time and in the book', async () => {
    const [first, last] = [await times(0), await times(2)];
    const about = await whole(0);
    expect([first.ms, first.version]).toEqual([about.ms, about.version]);
    expect(first.sentences.map(({ fraction }) => fraction)).toEqual([0, 10 / 85]);
    expect(first.sentences[0].ms).toBe(0);
    expect(first.sentences[1].ms).toBeGreaterThan(500);
    expect(first.sentences[1].ms).toBeLessThan(first.ms);
    expect(last.sentences[0]).toMatchObject({ ms: 0, fraction: 62 / 85 });
    // A place in the book, as it is kept and given back.
    const ats = [...first.sentences, ...last.sentences].map(({ at }) => at);
    expect(new Set(ats).size).toBe(4);
    expect(ats[1]).toMatch(/^said:0:1:[0-9a-f]{16}$/);
    expect([...pathsIn(sample('made.times'))].sort()).toEqual([...pathsIn(first)].sort());
  });

  it('have another version once a word is said otherwise', async () => {
    const before = await index();
    await world.ask('PUT', 'voices/corrections', { word: 'rained', said: 'poured' });
    await settled();
    await vi.waitFor(async () => expect((await index()).state).toBe('Ready'), 10_000);
    const after = await index();
    const versions = ({ chapters }: MadeIndex) => chapters.map((one) => one.isWhole && one.version);
    expect(versions(after)[0]).not.toBe(versions(before)[0]);
    expect(versions(after).slice(1)).toEqual(versions(before).slice(1));
  });

  it('are refused until they are whole, but the list says where they will begin', async () => {
    await world.db.delete(madeBooks);
    let goOn = () => {};
    engine.how.waits = (input) => (input === 'Nobody says this yet.' ? new Promise<void>((done) => (goOn = done)) : undefined);
    const more = [{ sentences: ['Nobody says this yet.'] }, ...chapters];
    await world.ask('PUT', 'made/rain', { title: 'Rain', author: 'Ann Other', voice: 'arthur', atNight: false, chapters: more });
    await vi.waitFor(async () => expect((await index()).state).toBe('Making'), 10_000);
    const about = await index();
    expect(about.chapters[0]).toEqual({ number: 0, isWhole: false, fraction: 0 });
    for (const what of ['sound', 'times']) expect((await get(`rain/chapters/0/${what}`)).statusCode).toBe(409);
    for (const path of ['rain/chapters/9/sound', 'rain/chapters/9/times', 'rain/chapters/-1/sound', 'snow', 'snow/chapters/0/sound'])
      expect((await get(path)).statusCode).toBe(404);
    await vi.waitFor(() => (goOn(), expect(service['busy']).toBe(false)), 10_000);
  });

  it('leave out only what nobody can say', async () => {
    const heard = await times(2);
    await world.db.delete(madeBooks);
    const voices = world.app.get(VoicesService, { strict: false });
    await voices.forget('arthur', ['It was late.']);
    engine.how.isBroken = true;
    engine.how.only = 'It was late.';
    const mute = { sentences: ['It was late.'] };
    await ask({ chapters: [{ ...chapters[2], sentences: ['It was late.', 'She stayed.'] }, mute, { sentences: [] }] });
    const [first, second, third] = (await index()).chapters;
    expect(first).toMatchObject({ isWhole: true });
    const left = await times(0);
    expect(left.sentences.map(({ ms }) => ms)).toEqual([0, 0]);
    expect(left.ms).toBeLessThan(heard.ms);
    expect((await get('rain/chapters/0/sound')).statusCode).toBe(200);
    for (const nothing of [second, third]) expect(nothing).toMatchObject({ isWhole: true, ms: 0 });
    expect((await get('rain/chapters/1/sound')).statusCode).toBe(204);
    expect((await times(1)).sentences).toMatchObject([{ ms: 0 }]);
  });

  it('find out once more what nobody can say, when it was not remembered or other sound is gone', async () => {
    await world.db.delete(madeBooks);
    const voices = world.app.get(VoicesService, { strict: false });
    await voices.forget('arthur', ['It was late.']);
    Object.assign(engine.how, { isBroken: true, only: 'It was late.' });
    await ask({ chapters: [{ sentences: ['She stayed.', 'It was late.', 'He left.'] }] });
    const mute = async () => (await world.db.select().from(madeBooks))[0].chapters[0].mute;
    const isWhole = async () => (await index()).chapters[0].isWhole;
    const again = async () => {
      expect(await isWhole()).toBe(false);
      await settled();
      await vi.waitFor(async () => expect(await isWhole()).toBe(true), 10_000);
      expect(await mute()).toEqual([1]);
    };
    expect(await mute()).toEqual([1]);
    // As it was written before anybody remembered them.
    await world.db.update(madeBooks).set({ chapters: [{ title: null, sentences: 3, made: 3 }] });
    await again();
    await voices.forget('arthur', ['She stayed.']);
    await again();
  });

  it('are not there when the book is removed while somebody asks', async () => {
    const repository = world.app.get(MadeRepository, { strict: false });
    const chapterOf = repository.chapterOf.bind(repository);
    for (const path of ['rain', 'rain/chapters/0/sound', 'rain/chapters/0/times']) {
      const spy = vi.spyOn(repository, 'chapterOf').mockImplementationOnce(async (...which) => {
        await world.db.delete(madeBooks);
        return chapterOf(...which);
      });
      expect([path, (await get(path)).statusCode]).toEqual([path, 404]);
      spy.mockRestore();
      await ask();
    }
  });

  it('are made again when some of their sound is gone', async () => {
    const before = await times(2);
    await world.app.get(VoicesService, { strict: false }).forget('arthur', ['It was late.']);
    expect((await get('rain/chapters/2/sound')).statusCode).toBe(409);
    await vi.waitFor(async () => expect((await get('rain/chapters/2/sound')).statusCode).toBe(200), 10_000);
    expect(await times(2)).toMatchObject({ ms: before.ms });
  });

  it('are for the one who asked for them, and only to be read with a key that may only read', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    for (const path of ['made/rain', 'made/rain/chapters/0/sound', 'made/rain/chapters/0/times'])
      expect((await world.ask('GET', path, undefined, accessToken)).status).toBe(404);
    const removed = await world.app.inject({ method: 'DELETE', url: '/api/v1/bookduet/made/rain', headers: { 'x-api-key': key } });
    expect(removed.statusCode).toBe(403);
  });
});
