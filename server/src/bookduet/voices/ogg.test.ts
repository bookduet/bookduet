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

/** Bit by bit, as the format describes it. */
function sumOf(page: Buffer): number {
  let sum = 0n;
  for (const byte of page)
    for (let bit = 7; bit >= 0; bit--) {
      const isOut = (sum >> 31n) & 1n;
      sum = ((sum << 1n) & 0xffffffffn) ^ ((isOut ^ BigInt((byte >> bit) & 1)) * 0x04c11db7n);
    }
  return Number(sum);
}

const sizesOf = (packet: Buffer): number[] => [...Array<number>(Math.floor(packet.length / 255)).fill(255), packet.length % 255];

/** A file with these packets whose pages end after so many [parts], also in the middle of a packet. */
function oggOf(packets: Buffer[], parts = 255): Buffer {
  const [sizes, bytes] = [packets.flatMap(sizesOf), Buffer.concat(packets)];
  const pages: Buffer[] = [];
  let sent = 0;
  for (let from = 0; from < sizes.length; from += parts) {
    const some = sizes.slice(from, from + parts);
    const long = some.reduce((sum, one) => sum + one, 0);
    pages.push(Buffer.concat([Buffer.from('OggS'), Buffer.alloc(22), Buffer.from([some.length, ...some]), bytes.subarray(sent, sent + long)]));
    sent += long;
  }
  return Buffer.concat(pages);
}

/** The packets of a joined file, and that its pages are as they have to be. */
function checked(ogg: Buffer): Buffer[] {
  const packets: Buffer[] = [Buffer.alloc(0)];
  let at = 0;
  for (const { size } of pagesOf(ogg)) {
    const page = Buffer.from(ogg.subarray(at, at + size));
    const sum = page.readUInt32LE(22);
    page.writeUInt32LE(0, 22);
    expect(sum).toBe(sumOf(page));
    let from = 27 + page[26];
    for (const long of page.subarray(27, from)) {
      packets[packets.length - 1] = Buffer.concat([packets.at(-1)!, page.subarray(from, (from += long))]);
      if (long < 255) packets.push(Buffer.alloc(0));
    }
    // Every page has whole packets.
    expect(packets.at(-1)).toHaveLength(0);
    at += size;
  }
  return packets.slice(0, -1);
}

describe('Sentences joined to one sound', () => {
  const ABOUT = Buffer.from('OpusHead\x01\x01\x38\x01\0\0\0\0\0\0\0', 'latin1');
  const NOTES = Buffer.from('OpusTags');
  /** That begins as Opus says how long it is, and is [long] bytes. */
  const packet = (long: number, ...begins: number[]) => Buffer.from(Array.from({ length: long }, (_, at) => begins[at] ?? (at * 7 + long) % 251));
  const A_FRAME = 9 << 3;

  it.each([255, 3])('have packets of any size, in files whose pages have %i parts', (parts) => {
    const first = [1, 254, 255, 256, 509, 510, 511, 1275].map((long) => packet(long, A_FRAME));
    const second = Array.from({ length: 300 }, (_, at) => packet(200 + at, A_FRAME));
    const whole = joined([oggOf([ABOUT, NOTES, ...first], parts), oggOf([ABOUT, NOTES, ...second], parts)]);
    expect(checked(whole)).toEqual([ABOUT, NOTES, ...first, ...second]);
    expect(lengthOf(whole)).toBe(308 * 960);
  });

  it('may have packets that fill a page before its second is over', () => {
    const all = Array.from({ length: 50 }, () => packet(60_000, 16 << 3));
    expect(checked(joined([oggOf([ABOUT, NOTES, ...all])]))).toEqual([ABOUT, NOTES, ...all]);
  });

  it.each([
    ['10 ms of speech', [0 << 3], 480],
    ['60 ms of speech', [3 << 3], 2880],
    ['20 ms of both', [13 << 3], 960],
    ['2.5 ms of music', [16 << 3], 120],
    ['two frames', [(9 << 3) | 1], 1920],
    ['two frames of two sizes', [(9 << 3) | 2], 1920],
    ['five frames', [(9 << 3) | 3, 5], 4800],
    ['six frames with more bits set', [(9 << 3) | 3, 0xc6], 5760],
  ])('count %s', (_, begins, samples) => {
    expect(lengthOf(oggOf([ABOUT, NOTES, packet(40, ...begins)]))).toBe(samples);
  });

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
