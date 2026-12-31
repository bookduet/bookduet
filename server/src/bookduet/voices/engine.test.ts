import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { ServiceUnavailableException } from '@nestjs/common';

import { fakeEngine } from '../../../test/bookduet/fake-engine';
import { ramp } from '../../../test/bookduet/wav';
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
  /** As the service does it, for a sentence of one piece. */
  const whole = async (all: Engine, text: string) => all.given(await all.say(text, speaker('sonya'), 1234), speaker('sonya'));
  const engine = (cards: string | string[] = [], engineUrl: string | undefined = beside.url) =>
    new Engine({ engineUrl, cardUrls: [cards].flat() }, recordings);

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
    const all = engine(isOnCard ? card.url : []);
    // Something longer was put before and after it. That is gone again, to the sample.
    expect((await whole(all, 'Входите')).samples.equals(ramp())).toBe(true);
    const [asked, around] = beside.asked;
    expect(around.input.length).toBeGreaterThan(30);
    expect(asked).toMatchObject({ model: 'gigaedge', voice: 'voice_1', input: 'Входите', seed: 1234 });
    expect((isOnCard ? card : beside).turned).toEqual(['miocodec']);

    await whole(all, 'Кто там?');
    expect(beside.asked).toHaveLength(3);
  });

  it('leave every other voice as it is', async () => {
    const read = { samples: ramp(), rate: 24_000 };
    for (const id of ['arthur', 'edmund', 'anna']) expect(await engine(card.url).given(read, speaker(id))).toBe(read);
    expect([...beside.turned, ...card.turned]).toEqual([]);
  });

  it('do without the graphics card what they can', async () => {
    const all = engine('http://127.0.0.1:9');
    expect((await whole(all, 'Входите')).samples.length).toBeGreaterThan(0);
    await expect(all.say('Come in.', speaker('edmund'), 1)).rejects.toThrow('do not answer');
    await expect(engine().say('Come in.', speaker('edmund'), 1)).rejects.toThrow('nowhere');
  });

  it('say which voices they have, and do not take a silent graphics card for one without models', async () => {
    const has = async (one: Engine) => {
      const models = await one.models();
      return ['arthur', 'edmund', 'anna', 'sonya'].filter((id) => one.has(speaker(id), models));
    };
    expect(await has(engine())).toEqual(['arthur', 'anna', 'sonya']);
    expect(await has(engine(card.url))).toEqual(['arthur', 'edmund', 'anna', 'sonya']);
    expect(await has(engine('http://127.0.0.1:9'))).toEqual(['arthur', 'edmund', 'anna', 'sonya']);
    beside.how.models = ['kokoro', 'gigaedge'];
    expect(await has(engine())).toEqual(['arthur', 'anna']);
    expect(await has(engine(card.url))).toEqual(['arthur', 'edmund', 'anna', 'sonya']);
    card.how.models = [];
    expect(await has(engine(card.url))).toEqual(['arthur', 'anna']);
    await expect(engine(card.url, 'http://127.0.0.1:9').models()).rejects.toThrow('do not answer');
  });

  it('answer for a voice when it can say something', async () => {
    const all = engine('http://127.0.0.1:9');
    for (const id of ['arthur', 'anna', 'sonya']) await expect(all.answers(speaker(id))).resolves.toBeUndefined();
    await expect(all.answers(speaker('edmund'))).rejects.toThrow(ServiceUnavailableException);
    await expect(engine().answers(speaker('edmund'))).rejects.toThrow(ServiceUnavailableException);
    await expect(engine(card.url).answers(speaker('edmund'))).resolves.toBeUndefined();
    // Its card is gone: it still names its models, and says nothing.
    card.how.isBroken = true;
    await expect(engine(card.url).answers(speaker('edmund'))).rejects.toThrow(ServiceUnavailableException);
    beside.how.cannotTurn = true;
    await expect(engine().answers(speaker('sonya'))).rejects.toThrow(ServiceUnavailableException);
  });

  it('turn to the processor when the graphics card fails', async () => {
    card.how.cannotTurn = true;
    expect((await whole(engine(card.url), 'Входите')).samples.equals(ramp())).toBe(true);
    expect([card.turned, beside.turned]).toEqual([['miocodec'], ['miocodec']]);
  });

  it('ask the first place that has the model, and the next one when it is silent or fails', async () => {
    const mac = await fakeEngine(['voxcpm2']);
    try {
      const both = engine([card.url, mac.url]);
      await both.say('One.', speaker('edmund'), 1);
      expect([card.asked.length, mac.asked.length]).toEqual([1, 0]);
      await engine(['http://127.0.0.1:9', mac.url]).say('Two.', speaker('edmund'), 1);
      card.how.isBroken = true;
      await both.say('Three.', speaker('edmund'), 1);
      card.how.models = ['miocodec'];
      await both.say('Four.', speaker('edmund'), 1);
      expect(mac.asked.map(({ input }) => input)).toEqual(['Two.', 'Three.', 'Four.']);
      expect(card.asked).toHaveLength(2);
      // The Mac has no model for other Russian speakers, and isn't asked.
      await whole(engine(mac.url), 'Входите');
      expect([mac.turned, beside.turned]).toEqual([[], ['miocodec']]);
    } finally {
      await mac.close();
    }
  });

  it('say how many texts they read at once', async () => {
    expect(await engine(card.url).together(speaker('edmund'))).toBe(1);
    card.how.together = 8;
    expect(await engine(card.url).together(speaker('edmund'))).toBe(8);
    expect(await engine(card.url).together(speaker('arthur'))).toBe(1);
    expect(await engine(['http://127.0.0.1:9', card.url]).together(speaker('edmund'))).toBe(8);
    expect(await engine('http://127.0.0.1:9').together(speaker('edmund'))).toBe(1);
  });

  it('are told what nobody waits for', async () => {
    await engine(card.url).say('Come in.', speaker('edmund'), 1);
    await engine(card.url).say('Come in.', speaker('edmund'), 1, true);
    expect(card.asked.map(({ ahead }) => ahead)).toEqual([undefined, true]);
  });

  it('refuse what they do not manage, and what is no sound', async () => {
    const all = engine();
    beside.how.cannotTurn = true;
    await expect(whole(all, 'Входите')).rejects.toThrow(CannotSay);
    beside.how.isMute = true;
    await expect(all.say('Hello.', speaker('arthur'), 1)).rejects.toThrow('something else than sound');
  });

  it('are only busy when they say so', async () => {
    beside.how.isBusy = true;
    await expect(engine().say('Hello.', speaker('arthur'), 1)).rejects.toThrow('busy');
  });

  it('are asked again for what is said around it when that went wrong', async () => {
    const all = engine();
    beside.how.waits = (input) => {
      beside.how.isBroken = input.length > 30;
      return undefined;
    };
    await expect(whole(all, 'Входите')).rejects.toThrow(CannotSay);
    beside.how.waits = null;
    beside.how.isBroken = false;
    expect((await whole(all, 'Входите')).samples.length).toBeGreaterThan(0);
  });
});

describe('The recordings', () => {
  it('are there for every voice that needs one', async () => {
    const recordings = new Recordings({ ffmpegPath: ffmpeg.path } as never);
    const needed = SPEAKERS.flatMap(({ recording }) => recording ?? []);
    expect(needed).toHaveLength(11);
    for (const name of needed) expect(Buffer.from(await recordings.of(name), 'base64').length).toBeGreaterThan(700_000);
    await expect(recordings.of('nobody')).rejects.toThrow('missing');
  });
});
