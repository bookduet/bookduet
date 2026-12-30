import type { Readable } from 'stream';

const SAMPLE = 64 * 1024;
/** The letters Russian uses most. In a wrong encoding a text has other ones. */
const COMMON_RUSSIAN = new Set('оеаинтсрвл');
const CYRILLIC = ['windows-1251', 'koi8-r', 'ibm866'];

/** The text of a file, in whatever encoding it was saved: Excel in Russia still writes windows-1251. */
export async function* textOf(content: Readable): AsyncGenerator<string> {
  let decoder: TextDecoder | undefined;
  let waiting: Buffer[] = [];
  let length = 0;
  for await (const chunk of content as AsyncIterable<Buffer>) {
    if (decoder) {
      yield decoder.decode(chunk, { stream: true });
      continue;
    }
    waiting.push(chunk);
    length += chunk.length;
    if (length < SAMPLE) continue;
    const start = Buffer.concat(waiting);
    waiting = [];
    decoder = new TextDecoder(encodingOf(start.subarray(0, SAMPLE)));
    yield decoder.decode(start, { stream: true });
  }
  if (decoder) return yield decoder.decode();
  const all = Buffer.concat(waiting);
  yield new TextDecoder(encodingOf(all)).decode(all);
}

export function encodingOf(sample: Buffer): string {
  if (startsWith(sample, 0xef, 0xbb, 0xbf)) return 'utf-8';
  if (startsWith(sample, 0xff, 0xfe) || isWide(sample, 1)) return 'utf-16le';
  if (startsWith(sample, 0xfe, 0xff) || isWide(sample, 0)) return 'utf-16be';
  return isUtf8(sample) ? 'utf-8' : oldEncodingOf(sample);
}

const startsWith = (sample: Buffer, ...bytes: number[]) => bytes.every((byte, at) => sample[at] === byte);

/** Whether every second byte says "Latin" or "Cyrillic", as in UTF-16. */
function isWide(sample: Buffer, first: number): boolean {
  let [all, known] = [0, 0];
  for (let at = first; at < sample.length; at += 2) {
    all++;
    if (sample[at] === 0 || sample[at] === 4) known++;
  }
  return all > 0 && known > all * 0.8;
}

function isUtf8(sample: Buffer): boolean {
  try {
    // The sample may end in the middle of a letter, which isn't an error here.
    new TextDecoder('utf-8', { fatal: true }).decode(sample, { stream: true });
    return true;
  } catch {
    return false;
  }
}

function oldEncodingOf(sample: Buffer): string {
  let [high, together] = [0, 0];
  for (let at = 0; at < sample.length; at++) {
    if (sample[at] < 0x80) continue;
    high++;
    if (sample[at + 1] >= 0x80) together++;
  }
  // A Russian word has nothing but such letters. In French one stands here and there.
  if (together * 2 < high) return 'windows-1252';
  const russian = (encoding: string) => [...new TextDecoder(encoding).decode(sample)].filter((letter) => COMMON_RUSSIAN.has(letter)).length;
  return CYRILLIC.map((encoding) => ({ encoding, letters: russian(encoding) })).reduce((a, b) => (b.letters > a.letters ? b : a)).encoding;
}
