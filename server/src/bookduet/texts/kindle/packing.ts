import { mustBe, part } from './records';

/** How the text of a Kindle book is packed. */
export type Unpack = (packed: Buffer) => Buffer;

const NONE = 1;
const PALM_DOC = 2;
const HUFFMAN = 17480;

/** A record is about 4 KB of text. One that isn't honest is not to fill the memory. */
const LONGEST_RECORD = 1024 * 1024;
const USUAL_RECORD = 4096;

/** [codes] gives the records that HUFFMAN needs, its table first. */
export async function packingOf(kind: number, codes: () => Promise<Buffer[]>): Promise<Unpack> {
  if (kind === NONE) return (packed) => packed;
  if (kind === PALM_DOC) return unpackPalmDoc;
  if (kind !== HUFFMAN) throw new Error(`Packed in an unknown way: ${kind}`);
  const [table, ...words] = await codes();
  const dictionary = new Dictionary(table, words);
  return (packed) => dictionary.unpack(packed);
}

class Unpacked {
  private bytes = Buffer.alloc(USUAL_RECORD);
  private length = 0;

  byte(byte: number): void {
    this.room(1);
    this.bytes[this.length++] = byte;
  }

  all(from: Buffer): void {
    this.room(from.length);
    from.copy(this.bytes, this.length);
    this.length += from.length;
  }

  /** What was written [distance] bytes ago, which may be written just now. */
  again(distance: number, length: number): void {
    if (distance < 1 || distance > this.length) throw new Error('Nothing so far back');
    for (let done = 0; done < length; done++) this.byte(this.bytes[this.length - distance]);
  }

  /** Without the room behind it: a dictionary has many words. */
  whole(): Buffer {
    return Buffer.from(this.bytes.subarray(0, this.length));
  }

  private room(more: number): void {
    const needed = this.length + more;
    if (needed > LONGEST_RECORD) throw new Error('Too long');
    if (needed <= this.bytes.length) return;
    const larger = Buffer.alloc(Math.max(needed, this.bytes.length * 2));
    this.bytes.copy(larger, 0, 0, this.length);
    this.bytes = larger;
  }
}

function unpackPalmDoc(packed: Buffer): Buffer {
  const to = new Unpacked();
  let at = 0;
  while (at < packed.length) {
    const one = packed[at++];
    if (one === 0 || (one >= 0x09 && one <= 0x7f)) to.byte(one);
    else if (one <= 0x08) {
      to.all(packed.subarray(at, at + one));
      at += one;
    } else if (one <= 0xbf) {
      if (at === packed.length) break;
      const pair = (one << 8) | packed[at++];
      to.again((pair & 0x3fff) >> 3, (pair & 0x07) + 3);
    } else {
      to.byte(0x20);
      to.byte(one ^ 0x80);
    }
  }
  return to.whole();
}

const MOST_BITS = 32;
const DEEPEST = 32;
const LONGEST_WORDS = 16 * 1024 * 1024;

/** Codes of different lengths, each for some words. The words may be packed in the same way. */
class Dictionary {
  /** By the first eight bits of a code: its length, whether that is all of it, and the last word of that length. */
  private readonly quick: number[] = [];
  /** By length: the least code of that length, and its last word. */
  private readonly least = [0];
  private readonly last = [0];
  private readonly words: { text: Buffer; isPlain: boolean }[] = [];
  /** How many words are being unpacked, each for the one before it, and how long all words are together. */
  private depth = 0;
  private unpacked = 0;

  constructor(table: Buffer, words: Buffer[]) {
    mustBe('HUFF', table);
    const quickAt = table.readInt32BE(8);
    const slowAt = table.readInt32BE(12);
    for (let first = 0; first < 256; first++) this.quick.push(table.readUInt32BE(quickAt + first * 4));
    for (let length = 1; length <= MOST_BITS; length++) {
      this.least.push(table.readUInt32BE(slowAt + (length - 1) * 8));
      this.last.push(table.readUInt32BE(slowAt + (length - 1) * 8 + 4));
    }
    for (const record of words) this.add(record);
  }

  unpack(packed: Buffer): Buffer {
    const to = new Unpacked();
    const end = packed.length * 8;
    let at = 0;
    while (at < end) {
      const bits = bitsAt(packed, at);
      const { length, last } = this.codeAt(bits);
      at += length;
      if (at > end) break;
      to.all(this.wordAt(last - (bits >>> (MOST_BITS - length))));
    }
    return to.whole();
  }

  private add(record: Buffer): void {
    mustBe('CDIC', record);
    const start = record.readInt32BE(4);
    const count = Math.min(1 << record.readInt32BE(12), record.readInt32BE(8) - this.words.length);
    for (let word = 0; word < count; word++) {
      const at = start + record.readUInt16BE(start + word * 2);
      const length = record.readUInt16BE(at);
      this.count(length & 0x7fff);
      this.words.push({ text: part(record, at + 2, length & 0x7fff), isPlain: (length & 0x8000) !== 0 });
    }
  }

  private codeAt(bits: number): { length: number; last: number } {
    const found = this.quick[bits >>> 24];
    let length = found & 0x1f;
    let last = found >>> 8;
    if ((found & 0x80) === 0) {
      while (length >= 1 && length <= MOST_BITS && bits >>> (MOST_BITS - length) < this.least[length]) length++;
      last = this.last[length];
    }
    if (length < 1 || length > MOST_BITS) throw new Error('No such code');
    return { length, last };
  }

  private count(length: number): void {
    this.unpacked += length;
    if (this.unpacked > LONGEST_WORDS) throw new Error('Too many words');
  }

  private wordAt(index: number): Buffer {
    const word = this.words[index];
    if (!word) throw new Error('No such word');
    if (!word.isPlain) {
      // In a damaged file a word may be made of itself.
      if (++this.depth > DEEPEST) throw new Error('A word without an end');
      word.text = this.unpack(word.text);
      word.isPlain = true;
      this.depth--;
      this.count(word.text.length);
    }
    return word.text;
  }
}

/** The 32 bits from bit [at] on, with zeros beyond the end. */
function bitsAt(bytes: Buffer, at: number): number {
  const first = at >>> 3;
  const over = at & 7;
  const four = ((bytes[first] << 24) | (bytes[first + 1] << 16) | (bytes[first + 2] << 8) | bytes[first + 3]) >>> 0;
  return over === 0 ? four : ((four << over) | (bytes[first + 4] >>> (8 - over))) >>> 0;
}
