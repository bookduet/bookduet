import type { FileHandle } from 'node:fs/promises';

import iconv from 'iconv-lite';

import { NoWords } from '../no-words';
import { packingOf } from './packing';
import { latin, NOTHING, part, Records } from './records';
import { type Table, tableOf } from './table';

const NEW_VERSION = 8;
const NEWER_AT = 121;
const LANGUAGE_AT = 524;
const SHORTEST_HEAD = 132;
const LENGTH_WITH_EXTRA = 0xe4;

/** All novels of a series in one file may have fifty million letters. */
const LONGEST = 64 * 1024 * 1024;

/** What the header of a Kindle book says, and the text of the book. A file may hold it twice, in the old way first. */
export class KindleFile {
  private constructor(
    private readonly records: Records,
    private readonly start: number,
    private readonly head: Buffer,
  ) {}

  /** Throws [NoWords] for a book that is locked, and other errors for one that is damaged. */
  static async of(file: FileHandle): Promise<KindleFile> {
    const records = await Records.of(file);
    const old = new KindleFile(records, 0, await headAt(records, 0));
    const newer = old.isNew ? undefined : old.more(NEWER_AT);
    const start = newer?.length === 4 ? newer.readInt32BE() : NOTHING;
    if (start === NOTHING) return old;
    try {
      return new KindleFile(records, start, await headAt(records, start));
    } catch (error) {
      if (error instanceof NoWords) throw error;
      // The old one is there too.
      return old;
    }
  }

  /** Whether it is of the newer kind (KF8), which is made of XHTML files as an EPUB is. */
  get isNew(): boolean {
    return this.head.readInt32BE(36) >= NEW_VERSION;
  }

  get language(): string | null {
    return this.more(LANGUAGE_AT)?.toString().trim() || null;
  }

  readonly text = (bytes: Buffer): string => (this.head.readInt32BE(28) === 1252 ? western(bytes) : bytes.toString());

  number(at: number): number {
    return at + 4 <= this.head.length ? this.head.readInt32BE(at) : NOTHING;
  }

  /** The table that a number of the header leads to. */
  async table(at: number): Promise<Table | null> {
    const index = this.number(at);
    return index === NOTHING ? null : tableOf((one) => this.record(one), index, this.text);
  }

  /** All of its text, unpacked. */
  async bytes(): Promise<Buffer> {
    const unpack = await packingOf(this.head.readUInt16BE(0), async () => {
      const codes: Buffer[] = [];
      for (let index = 0; index < this.number(116); index++) codes.push(await this.record(this.number(112) + index));
      return codes;
    });
    // What is behind the text of each record: for the reader of the page, or a letter that goes over its end.
    const extra = this.number(20) >= LENGTH_WITH_EXTRA ? this.number(240) & 0xffff : 0;
    const texts: Buffer[] = [];
    let length = 0;
    for (let index = 1; index <= this.head.readUInt16BE(8); index++) {
      const text = unpack(withoutExtra(await this.record(index), extra));
      length += text.length;
      if (length > LONGEST) throw new Error('Too long');
      texts.push(text);
    }
    return Buffer.concat(texts, length);
  }

  private record(index: number): Promise<Buffer> {
    return this.records.at(this.start + index);
  }

  /** What the list behind the header says about [about]. */
  private more(about: number): Buffer | undefined {
    const { head } = this;
    if (this.number(128) === NOTHING || (this.number(128) & 0x40) === 0) return undefined;
    const list = 16 + this.number(20);
    if (list < 0 || list + 12 > head.length || latin(head, list, 4) !== 'EXTH') return undefined;
    let at = list + 12;
    for (let left = head.readInt32BE(list + 8); left > 0 && at + 8 <= head.length; left--) {
      const length = head.readInt32BE(at + 4);
      if (head.readInt32BE(at) === about) return part(head, at + 8, length - 8);
      if (length < 8) break;
      at += length;
    }
    return undefined;
  }
}

/** Android has a letter for each of the five bytes without one. */
const western = (bytes: Buffer) => iconv.decode(bytes, 'win1252').replace(/\uFFFD/g, (_, at: number) => String.fromCharCode(bytes[at]));

async function headAt(records: Records, index: number): Promise<Buffer> {
  const head = await records.at(index);
  if (head.length < SHORTEST_HEAD || latin(head, 16, 4) !== 'MOBI') throw new Error('Not a Kindle book');
  if (head.readUInt16BE(12) !== 0) throw new NoWords('locked');
  return head;
}

function withoutExtra(record: Buffer, flags: number): Buffer {
  let end = record.length;
  for (let left = flags >>> 1; left; left >>>= 1) {
    if ((left & 1) === 0) continue;
    let length = 0;
    for (let at = Math.max(0, end - 4); at < end; at++) {
      if (record[at] & 0x80) length = 0;
      length = (length << 7) | (record[at] & 0x7f);
    }
    end = Math.max(0, end - length);
  }
  if (flags & 1 && end > 0) end = Math.max(0, end - (record[end - 1] & 3) - 1);
  return record.subarray(0, end);
}
