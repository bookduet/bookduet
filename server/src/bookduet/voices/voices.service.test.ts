import ffmpeg from '@ffmpeg-installer/ffmpeg';

import type { VoiceSettingsUpdate } from '@bookorbit/types';
import { tone } from '../../../test/bookduet/wav';
import { SPEAKERS } from './catalogue';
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
  const engine = {
    isSetUp: true,
    answers: () => Promise.resolve(),
    say: (text: string, _: unknown, seed: number) => {
      asked.push({ text, seed });
      return Promise.resolve(tone(100));
    },
  };
  let row: { value: string } | undefined;
  const settings = new VoicesSettings({
    findByKey: () => Promise.resolve(row),
    upsert: (_: string, value: string) => Promise.resolve(void (row = { value })),
  } as never);
  const service = new VoicesService(engine as never, said as never, settings, { ffmpegPath: ffmpeg.path } as never);
  const store = (value: object) => (row = { value: JSON.stringify(value) });
  return { service, engine, asked, store };
}

const CHOSEN: VoiceSettingsUpdate = { isOn: true, onlyAtNight: true, gigabytes: 20, voices: ['anna'] };

describe('VoicesService', () => {
  it('offers what was chosen, and speaks with every voice it knows', async () => {
    const { service } = world();
    expect((await service.list()).voices.map(({ id }) => id)).toEqual(SPEAKERS.filter(({ isUsual }) => isUsual).map(({ id }) => id));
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
