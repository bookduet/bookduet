import { packingOf } from './packing';

const PALM_DOC = 2;
const HUFFMAN = 17480;

/** Each code has [bits] bits, and all ones are the first word. A word is packed in the same way, or plain. */
function codes(bits: number, ...words: { text: Buffer; isPlain: boolean }[]): Buffer[] {
  const table = Buffer.alloc(24 + 1024 + 256);
  table.write('HUFF');
  table.writeUInt32BE(24, 8);
  table.writeUInt32BE(24 + 1024, 12);
  for (let first = 0; first < 256; first++) table.writeUInt32BE((((1 << bits) - 1) << 8) | 0x80 | bits, 24 + first * 4);
  const head = Buffer.alloc(16 + words.length * 2);
  head.write('CDIC');
  [16, words.length, 8].forEach((number, at) => head.writeUInt32BE(number, 4 + at * 4));
  let at = words.length * 2;
  for (const [index, { text }] of words.entries()) {
    head.writeUInt16BE(at, 16 + index * 2);
    at += 2 + text.length;
  }
  const all = words.flatMap(({ text, isPlain }) => {
    const length = Buffer.alloc(2);
    length.writeUInt16BE(text.length | (isPlain ? 0x8000 : 0));
    return [length, text];
  });
  return [table, Buffer.concat([head, ...all])];
}
const plain = (word: string) => ({ text: Buffer.from(word), isPlain: true });
const packed = (...bytes: number[]) => ({ text: Buffer.from(bytes), isPlain: false });

const unpackPalmDoc = async (...bytes: number[]) => (await packingOf(PALM_DOC, () => Promise.resolve([])))(Buffer.from(bytes)).toString();
const unpackWords = async (given: Buffer[], ...bytes: number[]) =>
  (await packingOf(HUFFMAN, () => Promise.resolve(given)))(Buffer.from(bytes)).toString();

describe('The text of a Kindle book', () => {
  it('repeats what it has said', async () => {
    // "abc" three times: a pair says how far back, and how much. 0xE1 is a space and an "a".
    const pair = 0x8000 | (3 << 3) | 3;
    expect(await unpackPalmDoc(0x61, 0x62, 0x63, pair >> 8, pair & 0xff)).toBe('abcabcabc');
    expect(await unpackPalmDoc(0xe1, 0x02, 0x41, 0x42)).toBe(' aAB');
    expect(await unpackPalmDoc(0x41, 0x80)).toBe('A');
    await expect(unpackPalmDoc(0x80, 0x40)).rejects.toThrow('Nothing so far back');
  });

  it('is made of words that may be made of others', async () => {
    // Eight bits are always eight words.
    expect(await unpackWords(codes(1, plain('ab'), packed(0xff)), 0xfe)).toBe('ab'.repeat(7 + 8));
  });

  it('is an error, and no endless one, when a word is made of itself', async () => {
    await expect(unpackWords(codes(1, plain('ab'), packed(0)), 0)).rejects.toThrow('A word without an end');
  });

  it('can fill neither the memory nor the stack', async () => {
    const eightTimes = Array.from({ length: 12 }, (_, word) => packed(...Array<number>(8).fill(255 - word)));
    await expect(unpackWords(codes(8, plain('ab'), ...eightTimes), 255 - 12)).rejects.toThrow(/Too/);
    const chain = Array.from({ length: 200 }, (_, word) => packed(255 - word));
    await expect(unpackWords(codes(8, plain('ab'), ...chain), 255 - 200)).rejects.toThrow('A word without an end');
    const long = Array.from({ length: 400_000 }, (_, at) => (at % 2 ? 0x0f : 0x80));
    await expect(unpackPalmDoc(0x61, ...long)).rejects.toThrow('Too long');
  });

  it('keeps no more of a word than there is', async () => {
    const words = Array.from({ length: 200 }, (_, word) => packed(255 - 200 - (word % 2)));
    const unpack = await packingOf(HUFFMAN, () => Promise.resolve(codes(8, ...words, plain('a'), plain('b'))));
    const { buffer, length } = unpack(Buffer.from([255 - 200]));
    // How large Node's shared room for small ones is differs. The one it was unpacked in is 4096.
    expect([length, buffer.byteLength === 4096]).toEqual([1, false]);
  });

  it('is packed in a way that is known', async () => {
    expect((await packingOf(1, () => Promise.resolve([])))(Buffer.from('A')).toString()).toBe('A');
    await expect(packingOf(3, () => Promise.resolve([]))).rejects.toThrow('unknown way');
  });
});
