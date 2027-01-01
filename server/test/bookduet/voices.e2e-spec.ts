import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import { fakeEngine } from './fake-engine';
import { sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

describe('The voices of the server', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let card: Awaited<ReturnType<typeof fakeEngine>>;
  let config: { engineUrl?: string; cardUrls: string[] };

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    engine = await fakeEngine();
    card = await fakeEngine(['voxcpm2', 'miocodec']);
    config = world.app.get(voicesConfig.KEY, { strict: false });
  }, 60_000);

  beforeEach(() => {
    config.engineUrl = engine.url;
    config.cardUrls = [];
    engine.how.isBroken = false;
    engine.asked.length = 0;
  });

  afterAll(async () => {
    await world?.close();
    await engine?.close();
    await card?.close();
  });

  const listen = async (method: 'GET' | 'POST', path: string, text?: string, token = world.adminToken, more: object = {}) => {
    const answer = await world.app.inject({
      method,
      url: `/api/v1/bookduet/voices/${path}`,
      headers: token ? { authorization: `Bearer ${token}` } : {},
      ...(text === undefined ? {} : { payload: { text, ...more } }),
    });
    return { status: answer.statusCode, type: answer.headers['content-type'], sound: answer.rawPayload };
  };

  it('are listed as the app expects them', async () => {
    const answer = await world.ask('GET', 'voices');
    expect(answer.status).toBe(200);
    expect(wrongIn(answer.body, 'Voices')).toEqual([]);
    expect(answer.body).toEqual(sample('voices'));
  });

  it('are none when the server has no engine', async () => {
    config.engineUrl = undefined;
    expect(await world.ask('GET', 'voices')).toEqual({ status: 200, body: { voices: [], learns: true, joins: true } });
    expect((await listen('POST', 'arthur/say', 'Hello.')).status).toBe(404);
  });

  it('say that they are away when the engine is', async () => {
    config.engineUrl = 'http://127.0.0.1:9';
    expect((await world.ask('GET', 'voices')).status).toBe(503);
    expect((await listen('POST', 'arthur/say', 'Is anybody there?')).status).toBe(503);
  });

  it('are more with a graphics card, and those come first', async () => {
    const names = async () => ((await world.ask('GET', 'voices')).body as { voices: { id: string }[] }).voices.map(({ id }) => id);
    config.cardUrls = [card.url];
    expect((await names()).slice(0, 8)).toEqual(['edmund', 'lily', 'harriet', 'ruth', 'toby', 'julian', 'walter', 'arthur']);
    expect(await listen('POST', 'edmund/say', 'I went back (at last).')).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(card.asked.map(({ model, input }) => [model, input])).toEqual([['voxcpm2', 'I went back, at last.']]);
    config.cardUrls = [];
    expect((await listen('POST', 'edmund/say', 'And without it?')).status).toBe(503);
  });

  it('read a paragraph in one go, and say each sentence of it alone', async () => {
    config.cardUrls = [card.url];
    card.asked.length = 0;
    const paragraph = ['The rain had stopped.', 'He went out.', 'Nobody saw him.'];
    const say = (at: number, more: object = {}) => listen('POST', 'edmund/say', paragraph[at], undefined, { paragraph, at, ...more });
    const all = [await say(1), await say(0), await say(2)];
    expect(all.map(({ status }) => status)).toEqual([200, 200, 200]);
    expect(card.asked.map(({ input }) => input)).toEqual([paragraph.join(' ')]);
    // Whoever tells of no paragraph, or of another one, hears it alone.
    await listen('POST', 'edmund/say', paragraph[1]);
    await say(1, { at: 0 });
    expect(card.asked.map(({ input }) => input)).toEqual([paragraph.join(' '), paragraph[1]]);
    for (const wrong of [{ paragraph: Array(101).fill('No.') }, { paragraph: [''] }, { at: -1 }]) expect((await say(1, wrong)).status).toBe(400);
  });

  it('can be another speaker with the reading of one of them', async () => {
    expect(await listen('POST', 'sonya/say', 'Кто там?')).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(engine.asked.at(-1)).toMatchObject({ model: 'gigaedge', voice: 'voice_1' });
    expect(engine.turned).toHaveLength(1);
  });

  it('can be heard before one chooses', async () => {
    const heard = await listen('GET', 'anna/sample');
    expect(heard).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(heard.sound.toString('latin1', 0, 4)).toBe('OggS');
    expect(engine.asked[0]).toMatchObject({ model: 'gigaedge', voice: 'voice_1', speed: 0.92 });
  });

  it('say what the app sends', async () => {
    const { text, ...more } = sample('say.request') as { text: string };
    expect(await listen('POST', 'sam/say', text, undefined, more)).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(engine.asked[0]).toMatchObject({ voice: 'am_puck', input: text });
  });

  it('say a sentence, and never make the same one twice', async () => {
    const all = await Promise.all([1, 2].map(() => listen('POST', 'arthur/say', 'It was the wind.')));
    const later = await listen('POST', 'arthur/say', 'It was the wind.');
    expect(all[0]).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(all[1].sound).toEqual(all[0].sound);
    expect(later.sound).toEqual(all[0].sound);
    expect(engine.asked.map(({ voice, input }) => [voice, input])).toEqual([['bm_george', 'It was the wind.']]);
    await listen('POST', 'eleanor/say', 'It was the wind.');
    expect(engine.asked).toHaveLength(2);
  });

  it('are silent for a moment where the text has no words', async () => {
    expect(await listen('POST', 'arthur/say', '* * *')).toMatchObject({ status: 200, type: 'audio/ogg' });
    expect(engine.asked).toEqual([]);
  });

  it('keep nothing of what went wrong', async () => {
    engine.how.isBroken = true;
    expect((await listen('POST', 'arthur/say', 'Try it again.')).status).toBe(500);
    engine.how.isBroken = false;
    expect((await listen('POST', 'arthur/say', 'Try it again.')).status).toBe(200);
  });

  it.each([
    ['nobody/say', 'Hello.', 404],
    ['arthur/say', '', 400],
    ['arthur/say', 'x'.repeat(1001), 400],
  ])('refuse %s with what they cannot do', async (path, text, status) => {
    expect((await listen('POST', path, text)).status).toBe(status);
  });

  it('are for those who have signed in', async () => {
    expect((await listen('POST', 'arthur/say', 'Hello.', '')).status).toBe(401);
    expect((await listen('GET', 'arthur/sample', undefined, '')).status).toBe(401);
  });
});
