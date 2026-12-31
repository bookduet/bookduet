import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { SchedulerRegistry } from '@nestjs/schedule';
import type { MadeBook, VoiceSettings } from '@bookorbit/types';

import { appSettings } from '../../src/db/schema';
import { madeBooks } from '../../src/bookduet/db/schema';
import { MadeService } from '../../src/bookduet/made/made.service';
import { RoomService } from '../../src/bookduet/made/room.service';
import { VoicesService } from '../../src/bookduet/voices/voices.service';
import { Said } from '../../src/bookduet/voices/said';
import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { fakeEngine } from './fake-engine';
import { sample } from './messages';
import { createWorld, type World } from './world';

describe('What the owner chooses about the voices', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let config: { engineUrl?: string };
  let made: MadeService;
  let isNight = false;

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    engine = await fakeEngine();
    config = world.app.get(voicesConfig.KEY, { strict: false });
    made = world.app.get(MadeService, { strict: false });
    for (const job of world.app.get(SchedulerRegistry, { strict: false }).getCronJobs().values()) void job.stop();
    vi.spyOn(made, 'isNight').mockImplementation(() => isNight);
  }, 60_000);

  beforeEach(async () => {
    config.engineUrl = engine.url;
    engine.asked.length = 0;
    isNight = false;
    await world.db.delete(madeBooks);
    await world.db.delete(appSettings);
  });

  afterAll(async () => {
    await world?.close();
    await engine?.close();
  });

  const USUAL = ['arthur', 'eleanor', 'sam', 'anna', 'dmitry', 'sonya', 'vera', 'maxim', 'nikolai'];
  const settings = async () => (await world.ask('GET', 'voices/settings')).body as VoiceSettings;
  const choose = (what: object) => world.ask('PUT', 'voices/settings', { isOn: true, onlyAtNight: false, gigabytes: 50, voices: USUAL, ...what });
  const offered = async () => ((await world.ask('GET', 'voices')).body as { voices: { id: string }[] }).voices.map(({ id }) => id);
  const settled = () => vi.waitFor(() => expect(made['busy']).toBe(false), 10_000);
  const ask = async (sentence: string) => {
    const answer = await world.ask('PUT', 'made/book', { ...(sample('made.request') as object), chapters: [{ sentences: [sentence] }] });
    await settled();
    return answer.status;
  };
  const book = async () => ((await world.ask('GET', 'made')).body as { books: MadeBook[] }).books[0];

  it('begins with the usual voices, and has more to add', async () => {
    const { voices, ...rest } = await settings();
    expect(rest).toEqual({ isSetUp: true, isOn: true, onlyAtNight: false, gigabytes: 50, usedBytes: expect.any(Number) as number });
    expect(voices.filter(({ isOffered, missing }) => isOffered && !missing).map(({ id }) => id)).toEqual(USUAL);
    expect(voices.find(({ id }) => id === 'edmund')).toMatchObject({ isUsual: true, missing: 'card' });
    expect(voices.filter(({ isUsual }) => !isUsual).map(({ id }) => id)).toContain('grace');
    expect(await offered()).toEqual(USUAL);
  });

  it('is what the app offers', async () => {
    expect((await choose({ voices: ['anna', 'grace'] })).status).toBe(200);
    expect(await offered()).toEqual(['grace', 'anna']);
    expect((await settings()).voices.filter(({ isOffered }) => isOffered).map(({ id }) => id)).toEqual(['grace', 'anna']);
  });

  it('lets a voice finish that is no longer offered', async () => {
    await choose({ voices: ['anna'] });
    const answer = await world.app.inject({
      method: 'POST',
      url: '/api/v1/bookduet/voices/arthur/say',
      headers: { authorization: `Bearer ${world.adminToken}` },
      payload: { text: 'I am still here.' },
    });
    expect(answer.statusCode).toBe(200);
  });

  it('has nobody read while the voices are off, and goes on when they are back', async () => {
    await choose({ onlyAtNight: true });
    expect(await ask('Not now.')).toBe(204);
    await choose({ isOn: false });
    isNight = true;
    await made.everyMinute();
    expect(await offered()).toEqual([]);
    expect((await world.ask('POST', 'voices/arthur/say', { text: 'Hello?' })).status).toBe(404);
    expect(engine.asked).toEqual([]);
    expect((await book()).state).toBe('Waiting');
    await choose({});
    await made.everyMinute();
    expect((await book()).state).toBe('Ready');
  });

  it('keeps a book that is being made waiting when the voices are turned off', async () => {
    let goOn = () => {};
    engine.how.waits = (input) => (input === 'First.' ? new Promise<void>((done) => (goOn = done)) : undefined);
    await world.ask('PUT', 'made/book', { ...(sample('made.request') as object), chapters: [{ sentences: ['First.', 'Second.'] }] });
    await vi.waitFor(() => expect(engine.asked).toHaveLength(1));
    await choose({ isOn: false });
    goOn();
    await settled();
    engine.how.waits = null;
    expect(await book()).toMatchObject({ state: 'Waiting', chapters: [{ made: 1 }] });
    expect(engine.asked).toHaveLength(1);
  });

  it('can leave whole books to the night, and says so to the app', async () => {
    await choose({ onlyAtNight: true });
    await ask('While you sleep.');
    expect(await book()).toMatchObject({ state: 'Waiting', atNight: true });
    isNight = true;
    await made.everyMinute();
    expect((await book()).state).toBe('Ready');
  });

  describe('and makes room', () => {
    const everyDay = () => world.app.get(RoomService, { strict: false }).everyDay();
    const said = () => world.app.get(Said, { strict: false });
    const make = async (...chapters: string[][]) => {
      await world.ask('PUT', 'made/book', { ...(sample('made.request') as object), chapters: chapters.map((sentences) => ({ sentences })) });
      await settled();
    };
    const lines = (what: string, count: number) => Array.from({ length: count }, (_, at) => `${what} ${at}.`);
    const lose = async (sentences: string[]) => world.app.get(VoicesService, { strict: false }).forget('arthur', sentences);
    const counts = async () => (await book()).chapters.map(({ made }) => made);
    const noRoom = () => world.db.insert(appSettings).values({ key: 'bookduet_voices', value: '{"gigabytes":0}' });

    it('as much as the owner says, and a book that lost its sound is no longer ready', async () => {
      await make(['Long ago.', 'Far away.']);
      await everyDay();
      expect((await book()).state).toBe('Ready');

      await noRoom();
      await everyDay();
      expect(await said().usedBytes()).toBe(0);
      expect(await book()).toMatchObject({ state: 'Stopped', chapters: [{ made: 0 }] });

      engine.asked.length = 0;
      await make(['Long ago.', 'Far away.']);
      expect((await book()).state).toBe('Ready');
      expect(engine.asked).toHaveLength(2);
    });

    it('but leaves a book ready that has a gap or two', async () => {
      const [short, long, half] = [lines('Short', 2), lines('Long', 20), lines('Half', 20)];
      await make(short, long, half);
      await lose([short[1], ...long.slice(3, 5)]);
      await everyDay();
      expect(await book()).toMatchObject({ state: 'Ready', chapters: [{ made: 2 }, { made: 20 }, { made: 20 }] });
      await lose(half.slice(10));
      await everyDay();
      expect((await book()).state).toBe('Stopped');
      expect(await counts()).toEqual([2, 20, 10]);
    });

    it('while a book is made, and that one is whole in the end', async () => {
      const [first, second] = [lines('First', 3), lines('Second', 3)];
      let goOn = () => {};
      engine.how.waits = (input) => (input === second[1] ? new Promise<void>((done) => (goOn = done)) : undefined);
      await world.ask('PUT', 'made/book', { ...(sample('made.request') as object), chapters: [first, second].map((sentences) => ({ sentences })) });
      await vi.waitFor(async () => expect(await counts()).toEqual([3, 1]));
      await noRoom();
      await everyDay();
      expect(await book()).toMatchObject({ state: 'Making', chapters: [{ made: 0 }, { made: 1 }] });
      engine.how.waits = null;
      goOn();
      await settled();
      expect(await book()).toMatchObject({ state: 'Ready', chapters: [{ made: 3 }, { made: 3 }] });
      for (const text of first) expect(await world.app.get(VoicesService, { strict: false }).kept('arthur', [text])).toEqual([true]);
    });
  });

  it('refuses voices that it does not have', async () => {
    expect((await choose({ voices: ['nobody'] })).status).toBe(400);
    expect((await choose({ isOn: 'yes' })).status).toBe(400);
    expect((await choose({ gigabytes: 0 })).status).toBe(400);
    expect(await offered()).toEqual(USUAL);
  });

  it('is for those who look after the server', async () => {
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    expect((await world.ask('GET', 'voices/settings', undefined, accessToken)).status).toBe(403);
    expect((await world.ask('PUT', 'voices/settings', { isOn: false, onlyAtNight: false, gigabytes: 50, voices: [] }, accessToken)).status).toBe(403);
  });

  it('is there to see when the server has no engine', async () => {
    config.engineUrl = undefined;
    expect(await settings()).toMatchObject({ isSetUp: false, isOn: true });
  });
});
