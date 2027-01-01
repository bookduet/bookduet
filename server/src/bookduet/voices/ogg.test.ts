import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { joined, lengthOf, skippedIn } from './ogg';
import { packed, secondsOf, silence, type Sound, throughFfmpeg } from './sound';

const RATE = 24_000;

/** A tone between two pauses, as sentences are. */
function sentence(ms: number, pitch: number): Sound {
  const tone = Buffer.alloc(((RATE * ms) / 1000) * 2);
  for (let at = 0; at < tone.length / 2; at++) {
    const edge = Math.min(1, at / 200, (tone.length / 2 - at) / 200);
    tone.writeInt16LE(Math.round(9000 * edge * Math.sin((2 * Math.PI * pitch * at) / RATE)), at * 2);
  }
  return { samples: Buffer.concat([silence(100, RATE), tone, silence(300, RATE)]), rate: RATE };
}

const packedAs = (sound: Sound) => packed(sound, ffmpeg.path);
/** What a player makes of it. */
const played = async (ogg: Buffer) => {
  const bytes = await throughFfmpeg(ffmpeg.path, ['-f', 'ogg', '-i', 'pipe:0', '-f', 's16le', '-ar', '48000', '-ac', '1', 'pipe:1'], ogg);
  return new Int16Array(new Uint8Array(bytes).buffer);
};

/** The pages of a file, as its format has them. */
function pagesOf(ogg: Buffer) {
  const pages: { flags: number; ends: bigint; serial: number; number: number; size: number }[] = [];
  for (let at = 0; at < ogg.length;) {
    expect(ogg.toString('latin1', at, at + 4)).toBe('OggS');
    const sizes = ogg.subarray(at + 27, at + 27 + ogg[at + 26]);
    const size = 27 + sizes.length + sizes.reduce((sum, one) => sum + one, 0);
    pages.push({
      ...{ flags: ogg[at + 5], ends: ogg.readBigInt64LE(at + 6), serial: ogg.readUInt32LE(at + 14) },
      ...{ number: ogg.readUInt32LE(at + 18), size },
    });
    at += size;
  }
  return pages;
}

describe('Sentences joined to one sound', () => {
  it('are one stream whose last page tells how long it is', async () => {
    const sounds = await Promise.all([sentence(1_000, 300), sentence(2_345, 500), sentence(333, 700)].map(packedAs));
    const whole = joined(sounds);
    const pages = pagesOf(whole);
    expect(new Set(pages.map(({ serial }) => serial)).size).toBe(1);
    expect(pages.map(({ number }) => number)).toEqual(pages.map((_, at) => at));
    expect(pages.map(({ flags }) => flags)).toEqual([2, ...pages.slice(1, -1).map(() => 0), 4]);
    // No page is longer than a second, so that a player finds any place soon.
    for (let at = 2; at < pages.length; at++) expect(Number(pages[at].ends - pages[at - 1].ends)).toBeLessThanOrEqual(48_000);

    const samples = sounds.reduce((sum, one) => sum + lengthOf(one), 0);
    expect(Number(pages.at(-1)!.ends)).toBe(samples);
    expect(lengthOf(whole)).toBe(samples);
    expect((await played(whole)).length).toBe(samples - skippedIn(whole));
  });

  it('sound as each of them does, each where the ones before it end', async () => {
    const all = [sentence(1_000, 300), sentence(2_345, 500), sentence(333, 700)];
    const sounds = await Promise.all(all.map(packedAs));
    const whole = await played(joined(sounds));
    let start = 0;
    for (const [at, sound] of sounds.entries()) {
      const alone = await played(sound);
      expect(lengthOf(sound) / 48_000 - secondsOf(all[at])).toBeLessThan(0.03);
      let most = 0;
      for (let place = 0; place < alone.length && start + place < whole.length; place++)
        most = Math.max(most, Math.abs(alone[place] - whole[start + place]));
      // No click where one begins: of 32767.
      expect(most).toBeLessThan(40);
      start += lengthOf(sound);
    }
  });

  it('may be one alone, or a great many', async () => {
    const one = await packedAs(sentence(50, 400));
    expect((await played(joined([one]))).length).toBe(lengthOf(one) - skippedIn(one));
    const many = joined(Array.from({ length: 400 }, () => one));
    expect((await played(many)).length).toBe(400 * lengthOf(one) - skippedIn(one));
  });

  it('are refused when they are something else', () => {
    expect(() => joined([])).toThrow('nothing');
    expect(() => lengthOf(Buffer.from('RIFF and so on, which is no Ogg file'))).toThrow('no Ogg');
  });
});
