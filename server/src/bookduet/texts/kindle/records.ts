import type { FileHandle } from 'node:fs/promises';

/** Every number that isn't there is all ones. */
export const NOTHING = -1;

const COUNT_AT = 76;
const LIST_AT = 78;
const ENTRY_LENGTH = 8;
const MOST_TIMES = 8;
/** Pictures are the largest, and nobody asks for those. */
const LONGEST = 64 * 1024 * 1024;

/** A part of [bytes]. Where a damaged file leads outside of them it is an error, and not a shorter part. */
export function part(bytes: Buffer, from: number, length: number): Buffer {
  if (from < 0 || length < 0 || from + length > bytes.length) throw new RangeError('It leads out of the file');
  return bytes.subarray(from, from + length);
}

export const latin = (bytes: Buffer, from: number, length: number): string => part(bytes, from, length).toString('latin1');

/** Throws unless this record says at its start that it is a [kind]. */
export function mustBe(kind: string, record: Buffer): void {
  if (record.toString('latin1', 0, kind.length) !== kind) throw new Error(`Not a ${kind}`);
}

/** The records of a Palm database, which every Kindle book but the newest kind is. */
export class Records {
  private constructor(
    private readonly file: FileHandle,
    private readonly starts: number[],
    /** How much more may be read. Of an honest file nothing is read many times. */
    private left: number,
  ) {}

  static async of(file: FileHandle): Promise<Records> {
    const { size } = await file.stat();
    const records = new Records(file, [], size * MOST_TIMES);
    const count = (await records.bytes(COUNT_AT, 2)).readUInt16BE();
    const list = await records.bytes(LIST_AT, count * ENTRY_LENGTH);
    for (let at = 0; at < count; at++) records.starts.push(list.readUInt32BE(at * ENTRY_LENGTH));
    records.starts.push(size);
    return records;
  }

  async at(index: number): Promise<Buffer> {
    if (index < 0 || index >= this.starts.length - 1) throw new Error(`No record ${index}`);
    const length = this.starts[index + 1] - this.starts[index];
    if (length < 0 || length > LONGEST) throw new Error(`A record of ${length} bytes`);
    return this.bytes(this.starts[index], length);
  }

  private async bytes(from: number, length: number): Promise<Buffer> {
    this.left -= length;
    if (this.left < 0) throw new Error('Read too often');
    const { buffer, bytesRead } = await this.file.read(Buffer.alloc(length), 0, length, from);
    if (bytesRead < length) throw new Error('The file is cut off');
    return buffer;
  }
}
