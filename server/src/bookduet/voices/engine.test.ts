import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { fakeEngine } from '../../../test/bookduet/fake-engine';
import { SPEAKERS } from './catalogue';
import { CannotSay, Engine } from './engine';
import { Recordings } from './recordings';

const speaker = (id: string) => SPEAKERS.find((one) => one.id === id)!;

describe('The engines of the voices', () => {
  let beside: Awaited<ReturnType<typeof fakeEngine>>;
  let card: Awaited<ReturnType<typeof fakeEngine>>;
  beforeEach(async () => {
    [beside, card] = [await fakeEngine(), await fakeEngine(['voxcpm2', 'miocodec'])];
  });
  afterEach(() => Promise.all([beside.close(), card.close()]));

  const recordings = new Recordings({ ffmpegPath: ffmpeg.path } as never);
  const engine = (cardUrl?: string, engineUrl: string | undefined = beside.url) => new Engine({ engineUrl, cardUrl }, recordings);

  it('imitate a recording on the graphics card', async () => {
    const sound = await engine(card.url).say('Come in.', speaker('edmund'), 7);
    expect(sound.rate).toBe(48_000);
    expect(beside.asked).toEqual([]);
    expect(card.asked).toHaveLength(1);
    expect(card.asked[0]).toMatchObject({ model: 'voxcpm2', input: 'Come in.', seed: 7, options: { ultimate_clone: true } });
    expect(card.asked[0].reference_text).toContain('The door was open');
    expect(Buffer.from(card.asked[0].voice_ref!.data, 'base64').toString('latin1', 0, 4)).toBe('RIFF');
  });

  it.each([
    ['beside the server', false],
    ['on the graphics card, when there is one', true],
  ])('give what one voice has read to another speaker %s', async (_, isOnCard) => {
    const all = engine(isOnCard ? card.url : undefined);
    const sound = await all.say('Входите', speaker('sonya'), 1234);
    // The fake says everything in half a second. What was put before and after it is gone again.
    expect(sound.rate).toBe(44_100);
    expect(sound.samples.length / 2 / sound.rate).toBeCloseTo(0.5, 2);
    expect(beside.asked.map(({ model, voice }) => [model, voice])).toEqual([
      ['gigaedge', 'voice_1'],
      ['gigaedge', 'voice_1'],
    ]);
    const [turned] = (isOnCard ? card : beside).turned;
    expect(turned.model).toBe('miocodec');
    expect(turned.seconds).toBeGreaterThan(1);

    await all.say('Кто там?', speaker('sonya'), 1234);
    expect(beside.asked).toHaveLength(3);
  });

  it('say which voices they have', async () => {
    const has = async (one: Engine) => {
      const models = await one.models();
      return ['arthur', 'edmund', 'anna', 'sonya'].filter((id) => one.has(speaker(id), models));
    };
    expect(await has(engine())).toEqual(['arthur', 'anna', 'sonya']);
    expect(await has(engine(card.url))).toEqual(['arthur', 'edmund', 'anna', 'sonya']);
    beside.how.models = ['kokoro', 'gigaedge'];
    expect(await has(engine())).toEqual(['arthur', 'anna']);
    await expect(engine('http://127.0.0.1:9').models()).rejects.toThrow('do not answer');
  });

  it('answer for a voice when all that it needs answers', async () => {
    const all = engine('http://127.0.0.1:9');
    await expect(all.answers(speaker('anna'))).resolves.toBeUndefined();
    await expect(all.answers(speaker('edmund'))).rejects.toThrow('do not answer');
    await expect(all.answers(speaker('sonya'))).rejects.toThrow('do not answer');
    await expect(engine().answers(speaker('edmund'))).rejects.toThrow('graphics card');
  });

  it('refuse what they do not manage, and are asked again for what went wrong before', async () => {
    beside.how.isBroken = true;
    const all = engine();
    await expect(all.say('Входите', speaker('sonya'), 1)).rejects.toThrow(CannotSay);
    beside.how.isBroken = false;
    expect((await all.say('Входите', speaker('sonya'), 1)).samples.length).toBeGreaterThan(0);
    beside.how.isMute = true;
    await expect(all.say('Hello.', speaker('arthur'), 1)).rejects.toThrow('something else than sound');
    await expect(all.say('Кто там?', speaker('sonya'), 1)).rejects.toThrow('something else than sound');
  });
});

describe('The recordings', () => {
  it('are there for every voice that needs one', async () => {
    const recordings = new Recordings({ ffmpegPath: ffmpeg.path } as never);
    const needed = SPEAKERS.flatMap(({ recording }) => recording ?? []);
    expect(needed).toHaveLength(11);
    for (const name of needed) expect(Buffer.from(await recordings.of(name), 'base64').length).toBeGreaterThan(700_000);
    await expect(recordings.of('nobody')).rejects.toThrow('ffmpeg ended');
  });
});
