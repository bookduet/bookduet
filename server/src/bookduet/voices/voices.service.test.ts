import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { ServiceUnavailableException } from '@nestjs/common';

import type { VoiceSettingsUpdate } from '@bookorbit/types';
import { tone } from '../../../test/bookduet/wav';
import type { Change } from '../stresses/words';
import { SPEAKERS, type Speaker } from './catalogue';
import { Engine, type Models } from './engine';
import { secondsOf, type Sound } from './sound';
import { VoicesService } from './voices.service';
import { VoicesSettings } from './voices.settings';

function world() {
  const kept = new Map<string, Buffer>();
  const said = {
    find: (name: string) => Promise.resolve(kept.get(name) ?? null),
    has: (name: string) => Promise.resolve(kept.has(name)),
    keep: (name: string, sound: Buffer) => Promise.resolve(void kept.set(name, sound)),
    forget: (name: string) => Promise.resolve(void kept.delete(name)),
    usedBytes: () => Promise.resolve([...kept.values()].reduce((all, { length }) => all + length, 0)),
  };
  const asked: { text: string; seed: number }[] = [];
  const how: { cardUrl?: string; models: string[] | null } = { models: ['kokoro', 'gigaedge', 'miocodec'] };
  const engine = {
    isSetUp: true,
    answers: vi.fn(() => Promise.resolve()),
    models: () =>
      how.models ? Promise.resolve({ here: new Map(how.models.map((id) => [id, 1])), there: null }) : Promise.reject(new Error('silent')),
    hasCard: false,
    has: (speaker: Speaker, models: Models | null) =>
      new Engine({ engineUrl: 'here', cardUrls: how.cardUrl ? [how.cardUrl] : [] }, null as never).has(speaker, models),
    say: (text: string, _: unknown, seed: number): Promise<Sound> => {
      asked.push({ text, seed });
      return Promise.resolve({ samples: tone(100), rate: 24_000 });
    },
    given: vi.fn((read: Sound) => Promise.resolve(read)),
  };
  let row: { value: string } | undefined;
  const settings = new VoicesSettings({
    findByKey: () => Promise.resolve(row),
    upsert: (_: string, value: string) => Promise.resolve(void (row = { value })),
  } as never);
  /** What is known of a sentence, and what somebody could still find out. */
  const stresses = { known: new Map<string, Change[]>(), soon: new Map<string, Change[]>() };
  const told = {
    soon: (text: string) => Promise.resolve(stresses.known.get(text) ?? stresses.soon.get(text) ?? []),
    known: (texts: string[]) => Promise.resolve(texts.map((text) => stresses.known.get(text) ?? null)),
  };
  const service = new VoicesService(engine as never, said as never, settings, told as never, { ffmpegPath: ffmpeg.path } as never);
  const store = (value: object) => (row = { value: JSON.stringify(value) });
  return { service, engine, asked, store, how, kept, stresses };
}

const CHOSEN: VoiceSettingsUpdate = { isOn: true, onlyAtNight: true, gigabytes: 20, voices: ['anna'] };

const offered = async (service: VoicesService) => (await service.list()).voices.map(({ id }) => id);

describe('VoicesService', () => {
  it('offers what was chosen, and speaks with every voice it knows', async () => {
    const { service } = world();
    expect(await offered(service)).toEqual(['arthur', 'eleanor', 'sam', 'anna', 'dmitry', 'sonya', 'vera', 'maxim', 'nikolai']);
    expect(await service.choose(CHOSEN)).toMatchObject({ isSetUp: true, isOn: true, onlyAtNight: true, gigabytes: 20, usedBytes: 0 });
    expect((await service.list()).voices).toEqual([{ id: 'anna', name: 'Анна', language: 'ru', about: 'Calm' }]);
    expect(await service.has('arthur')).toBe(true);
    expect(await service.has('nobody')).toBe(false);
  });

  it('knows a voice also while the voices are off', async () => {
    const { service } = world();
    await service.choose({ ...CHOSEN, isOn: false });
    expect(await service.has('anna')).toBe(false);
    expect(service.knows('anna')).toBe(true);
    await expect(service.say('anna', 'Привет.')).rejects.toThrow('no such voice');
  });

  it('takes the usual for what an older version did not ask about', async () => {
    const { service, store } = world();
    store({ isOn: true, voices: ['sam'] });
    expect(await service.settings()).toMatchObject({ gigabytes: 50, onlyAtNight: false });
    expect((await service.list()).voices.map(({ id }) => id)).toEqual(['sam']);
  });

  it('offers only what can be heard here, and tells the owner why the others are not', async () => {
    const { service, how } = world();
    const missing = async () => Object.fromEntries((await service.settings()).voices.map(({ id, missing }) => [id, missing]));
    expect(await missing()).toMatchObject({ edmund: 'card', arthur: undefined, sonya: undefined });

    how.models = ['kokoro', 'gigaedge'];
    expect(await offered(service)).toEqual(['arthur', 'eleanor', 'sam', 'anna', 'dmitry']);
    expect(await missing()).toMatchObject({ edmund: 'card', arthur: undefined, sonya: 'model' });

    how.cardUrl = 'there';
    expect((await offered(service))[0]).toBe('edmund');
    expect(await missing()).toMatchObject({ edmund: undefined, sonya: undefined });
  });

  it('does not take a silent engine for one without voices', async () => {
    const { service, how } = world();
    how.models = null;
    await expect(service.list()).rejects.toThrow('silent');
    expect((await service.settings()).voices.find(({ id }) => id === 'sonya')).not.toHaveProperty('missing');
  });

  it('asks only the engine that a voice needs whether it is there', async () => {
    const { service, engine } = world();
    await service.answers('anna');
    expect(engine.answers).toHaveBeenCalledWith(SPEAKERS.find(({ id }) => id === 'anna'));
    engine.isSetUp = false;
    await expect(service.answers('anna')).rejects.toThrow('no engine');
  });

  it('finds what an older version has made', async () => {
    const { service, kept } = world();
    await service.say('sam', 'Hello.');
    expect([...kept.keys()]).toEqual(['9b913c7979502f89acc9cf9dbf5135f1fcc71858186d41c24ab2fd085c6f0cb7']);
  });

  it('says a sentence once, and again when it was forgotten', async () => {
    const { service, asked } = world();
    const [one, other] = await Promise.all([service.say('sam', 'Hello.'), service.say('sam', 'Hello.')]);
    expect(other).toEqual(one);
    expect(asked).toEqual([{ text: 'Hello.', seed: 1234 }]);
    expect(await service.kept('sam', ['Hello.', 'Goodbye.'])).toEqual([true, false]);
    expect(await service.kept('nobody', ['Hello.'])).toEqual([false]);

    await service.forget('sam', ['Hello.']);
    expect(await service.kept('sam', ['Hello.'])).toEqual([false]);
    await service.say('sam', 'Hello.');
    expect(asked).toHaveLength(2);
  });

  it('says a word as it is meant, and finds and forgets its sound by that', async () => {
    const { service, asked, kept, stresses } = world();
    const text = 'Старый замок.';
    await service.say('anna', text);
    stresses.known.set(text, [{ at: 7, word: 'замок', said: 'за\u0301мок' }]);
    expect(await service.kept('anna', [text])).toEqual([false]);
    await service.say('anna', text);
    expect(asked.map((one) => one.text)).toEqual(['Старый замок', 'Старый з+амок']);
    expect(await service.kept('anna', [text])).toEqual([true]);
    expect(service.isStressed('anna')).toBe(true);

    await service.forget('anna', [text]);
    expect(kept.size).toBe(0);
    await service.say('sam', text);
    expect(asked.at(-1)?.text).toBe(text);
    expect(service.isStressed('sam')).toBe(false);
  });

  it('says a word rather as it was said before than not at all', async () => {
    const { service, engine, stresses } = world();
    const text = 'Старый замок.';
    const before = await service.say('anna', text);
    stresses.known.set(text, [{ at: 7, word: 'замок', said: 'за\u0301мок' }]);
    const say = vi.spyOn(engine, 'say').mockRejectedValue(new ServiceUnavailableException());
    expect(await service.heard('anna', text, (as) => as)).toEqual(before);
    await expect(service.say('anna', text)).rejects.toThrow(ServiceUnavailableException);
    await expect(service.heard('anna', 'Новый замок.', (as) => as)).rejects.toThrow(ServiceUnavailableException);
    await expect(service.heard('sam', text, (as) => as)).rejects.toThrow(ServiceUnavailableException);
    say.mockRestore();
    expect(await service.heard('anna', text, (as) => as)).toEqual(before);
  });

  it('lets nobody who listens wait for what is made ahead', async () => {
    const { service, engine } = world();
    const asked: [boolean, () => void][] = [];
    const reads = (_: string, __: unknown, ___: number, ahead = false) =>
      new Promise<Sound>((done) => asked.push([ahead, () => done({ samples: tone(100), rate: 24_000 })]));
    Object.assign(engine, { say: reads });
    const say = (ahead: boolean) => service.say('arthur', 'Good evening.', undefined, ahead);

    const sounds = [say(true)];
    await vi.waitFor(() => expect(asked).toHaveLength(1));
    const listeners = [say(false), say(false)];
    await vi.waitFor(() => expect(asked).toHaveLength(2));
    sounds.push(say(true));
    expect(asked.map(([ahead]) => ahead)).toEqual([true, false]);
    asked[1][1]();
    await Promise.all([...listeners, sounds[1]]);
    expect(asked).toHaveLength(2);
    asked[0][1]();
    await sounds[0];
  });

  it('gives a whole sentence to the speaker at once, pauses and all', async () => {
    const { service, engine, asked } = world();
    await service.say('sonya', 'Ты где? — спросил он.');
    expect(asked).toHaveLength(2);
    expect(engine.given).toHaveBeenCalledOnce();
    expect(secondsOf(engine.given.mock.calls[0][0])).toBeGreaterThan(0.4);
    await service.say('sonya', '* * *');
    expect(engine.given).toHaveBeenCalledOnce();
  });

  it('has a sample of every voice', async () => {
    const { service, asked } = world();
    for (const { id } of SPEAKERS) expect((await service.sample(id)).toString('latin1', 0, 4)).toBe('OggS');
    expect(asked.length).toBeGreaterThanOrEqual(SPEAKERS.length);
  });
});

describe('The voices', () => {
  it('have an id and a name of their own, for an app keeps them by it', () => {
    for (const what of ['id', 'name'] as const) expect(new Set(SPEAKERS.map((one) => one[what])).size).toBe(SPEAKERS.length);
  });
});
