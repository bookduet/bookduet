import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { NotFoundException } from '@nestjs/common';

import type { MadeChapter } from '@bookorbit/types';
import { tone } from '../../../test/bookduet/wav';
import { lengthOf } from '../voices/ogg';
import { packed } from '../voices/sound';
import { textOf, type Told } from '../voices/told';
import { ChaptersService } from './chapters.service';
import { MadeController } from './made.controller';

const TEXTS = [['He came.', 'She left.'], ['Silence.'], ['It rained.']];

describe('ChaptersService', () => {
  let sounds: Map<string, Buffer>;
  let row: { id: number; chapters: { title: string | null; sentences: number; made: number; mute?: number[] }[] };
  let texts: string[][];
  const lost = vi.fn();

  const repository = {
    of: () => Promise.resolve([{ ...row, key: 'book', userId: 1, title: 'Rain', author: 'Ann Other', voice: 'arthur', book: null }]),
    chapterOf: (_: number, number: number) => Promise.resolve({ sentences: texts[number] ?? [], paragraphs: null }),
    lettersOf: () => Promise.resolve(texts.map((chapter) => chapter.join('').length)),
  };
  const voices = {
    languageOf: () => 'en',
    there: (_: string, all: Told[]) => Promise.resolve(all.map((one) => sounds.get(textOf(one)) ?? null)),
  };
  const service = new ChaptersService(
    repository as never,
    { lost, stateOf: () => 'Ready' } as never,
    voices as never,
    { of: () => Promise.resolve((text: string) => text) } as never,
  );
  const chapters = async () => (await service.index(1, 'book')).chapters;
  const whole = async (number: number) => (await chapters())[number] as Extract<MadeChapter, { isWhole: true }>;

  beforeEach(async () => {
    lost.mockClear();
    texts = TEXTS;
    row = { id: 7, chapters: TEXTS.map(({ length }, at) => ({ title: at ? null : 'First', sentences: length, made: length })) };
    row.chapters[1].mute = [0];
    const said = ['He came.', 'She left.', 'It rained.'];
    const all = await Promise.all(said.map((_, at) => packed({ samples: tone(400 + 200 * at), rate: 24_000 }, ffmpeg.path)));
    sounds = new Map(said.map((text, at) => [text, all[at]]));
  });

  it('tells how long each chapter is, where it begins, and when each sentence does', async () => {
    const [first, second, third] = await chapters();
    expect(first).toMatchObject({ number: 0, title: 'First', fraction: 0, isWhole: true });
    expect(second).toMatchObject({ number: 1, fraction: 17 / 35, isWhole: true, ms: 0 });
    expect(third).toMatchObject({ number: 2, fraction: 25 / 35, isWhole: true });
    const { ms, version, sentences } = await service.times(1, 'book', 0);
    expect({ ms, version }).toEqual({ ms: (await whole(0)).ms, version: (await whole(0)).version });
    expect(sentences.map(({ fraction }) => fraction)).toEqual([0, 8 / 35]);
    expect(sentences[1].ms).toBe(Math.round(lengthOf(sounds.get('He came.')!) / 48));
  });

  it('has no sound where nobody can say anything', async () => {
    expect(await service.sound(1, 'book', 1)).toBeNull();
    expect((await service.sound(1, 'book', 2))?.version).toBe((await whole(2)).version);
  });

  it('has another version when a sentence sounds otherwise', async () => {
    const before = await whole(0);
    sounds.set('She left.', sounds.get('It rained.')!);
    expect((await whole(0)).version).not.toBe(before.version);
  });

  it('has lost sound made again from the first missing sentence on', async () => {
    sounds.delete('She left.');
    await expect(service.sound(1, 'book', 0)).rejects.toMatchObject({ status: 409 });
    expect(lost.mock.calls).toEqual([[7, 0, 1]]);
    expect((await chapters())[0]).toEqual({ number: 0, title: 'First', fraction: 0, isWhole: false });
  });

  it('waits for what is still to be made, and loses nothing by it', async () => {
    row.chapters[2].made = 0;
    await expect(service.times(1, 'book', 2)).rejects.toMatchObject({ status: 409 });
    expect(lost).not.toHaveBeenCalled();
  });

  it('knows neither other books and chapters, nor one that is removed just now', async () => {
    await expect(service.index(1, 'other')).rejects.toThrow(NotFoundException);
    await expect(service.sound(1, 'book', 9)).rejects.toThrow(NotFoundException);
    texts = [];
    await expect(service.index(1, 'book')).rejects.toThrow(NotFoundException);
    await expect(service.sound(1, 'book', 1)).rejects.toThrow(NotFoundException);
  });

  it('sends the part of a sound that was asked for', async () => {
    const controller = new MadeController({} as never, service);
    const ask = async (number: number, headers: Record<string, string> = {}) => {
      const answer = { status: 200, headers: {} as Record<string, string>, body: undefined as Buffer | undefined };
      const reply = {
        status: (status: number) => ((answer.status = status), reply),
        header: (name: string, value: string) => ((answer.headers[name] = value), reply),
        headers: (more: object) => (Object.assign(answer.headers, more), reply),
        type: () => reply,
        send: (body?: Buffer) => ((answer.body = body), reply),
      };
      await controller.soundOf({ id: 1 } as never, 'book', number, headers, reply as never);
      return answer;
    };
    const { sound, version } = (await service.sound(1, 'book', 0))!;
    expect(await ask(0)).toMatchObject({ status: 200, headers: { etag: `"${version}"` }, body: sound });
    const part = await ask(0, { range: 'bytes=10-19' });
    expect([part.status, part.headers['content-range'], part.body]).toEqual([206, `bytes 10-19/${sound.length}`, sound.subarray(10, 20)]);
    expect((await ask(0, { range: `bytes=${sound.length}-` })).status).toBe(416);
    expect((await ask(0, { 'if-none-match': `"${version}"` })).status).toBe(304);
    expect((await ask(1)).status).toBe(204);
  });
});
