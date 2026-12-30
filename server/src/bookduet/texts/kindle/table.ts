import { latin, mustBe, part } from './records';

const LABELS_IN_RECORD = 0x10000;
/** The table of a thick book has some hundred thousand letters and numbers. */
const MOST = 2_000_000;

/** One entry of a [Table]: its name, and numbers by what they are about. */
export interface Entry {
  name: string;
  numbers: Map<number, number[]>;
}

/** A table of a Kindle book: of its parts, or of its chapters. */
export interface Table {
  entries: Entry[];
  labels: Map<number, string>;
}

/** What an entry has numbers about. */
interface Tag {
  about: number;
  each: number;
  mask: number;
  isEnd: boolean;
}

/** The table that starts in record [at]. */
export async function tableOf(records: (index: number) => Promise<Buffer>, at: number, text: (bytes: Buffer) => string): Promise<Table> {
  const head = await records(at);
  mustBe('INDX', head);
  const parts = head.readInt32BE(24);
  const tagsAt = head.readInt32BE(4);
  const tags = times(Math.min(Math.trunc((head.readInt32BE(tagsAt + 4) - 12) / 4), head.length), (index): Tag => {
    const tag = tagsAt + 12 + index * 4;
    return {
      about: head.readUInt8(tag),
      each: head.readUInt8(tag + 1),
      mask: head.readUInt8(tag + 2),
      isEnd: (head.readUInt8(tag + 3) & 1) === 1,
    };
  });
  const flags = head.readInt32BE(tagsAt + 8);
  const room = new Room();
  const entries: Entry[] = [];
  for (let index = 1; index <= parts; index++) for (const entry of entriesOf(await records(at + index), tags, flags, room)) entries.push(entry);
  const labels = new Map<number, string>();
  for (let index = 0; index < head.readInt32BE(52); index++) {
    for (const [place, label] of labelsOf(await records(at + parts + 1 + index), room)) labels.set(index * LABELS_IN_RECORD + place, text(label));
  }
  return { entries, labels };
}

function entriesOf(record: Buffer, tags: Tag[], flags: number, room: Room): Entry[] {
  mustBe('INDX', record);
  const list = record.readInt32BE(20) + 4;
  return times(Math.min(record.readInt32BE(24), record.length), (index) => {
    const at = record.readUInt16BE(list + index * 2);
    const length = record.readUInt8(at);
    room.take(1 + length + tags.length);
    return { name: latin(record, at + 1, length), numbers: numbersOf(record, at + 1 + length, tags, flags, room) };
  });
}

function numbersOf(record: Buffer, flagsAt: number, tags: Tag[], flags: number, room: Room): Map<number, number[]> {
  const from = new Reading(record, flagsAt + flags, room);
  let flag = flagsAt;
  // First how many numbers there are about each thing, or how many bytes they take; then the numbers.
  const counts: { about: number; count: number; bytes: number }[] = [];
  for (const { about, each, mask, isEnd } of tags) {
    if (isEnd) {
      flag++;
      continue;
    }
    const value = record.readUInt8(flag) & mask;
    const isLong = value === mask && (mask & (mask - 1)) !== 0;
    counts.push({ about, count: isLong ? 0 : (value >>> zerosBelow(mask)) * each, bytes: isLong ? from.number() : 0 });
  }
  const numbers = new Map<number, number[]>();
  for (const { about, count, bytes } of counts) {
    const end = from.at + bytes;
    numbers.set(about, bytes === 0 ? times(count, () => from.number()) : from.numbersUntil(end));
  }
  return numbers;
}

function* labelsOf(record: Buffer, room: Room): Generator<[number, Buffer]> {
  const from = new Reading(record, 0, room);
  while (from.at < record.length) {
    const { at } = from;
    const length = from.number();
    if (length > record.length - from.at) break;
    room.take(length);
    yield [at, part(record, from.at, length)];
    from.at += length;
  }
}

function times<T>(count: number, make: (index: number) => T): T[] {
  if (count < 0) throw new RangeError('Fewer than none');
  return Array.from({ length: count }, (_, index) => make(index));
}

const zerosBelow = (mask: number) => (mask === 0 ? 8 : 31 - Math.clz32(mask & -mask));

/** How much a table may still hold. In a file that isn't honest many entries are in one place. */
class Room {
  private left = MOST;

  take(some: number): void {
    this.left -= some;
    if (this.left < 0) throw new Error('Too much in a table');
  }
}

/** Numbers of one to four bytes, seven bits in each. The last byte of a number has its highest bit set. */
class Reading {
  constructor(
    private readonly record: Buffer,
    public at: number,
    private readonly room: Room,
  ) {}

  number(): number {
    this.room.take(1);
    if (this.at >= this.record.length) throw new Error('The record is over');
    let number = 0;
    for (let bytes = 0; bytes < 4 && this.at < this.record.length; bytes++) {
      const byte = this.record.readUInt8(this.at++);
      number = (number << 7) | (byte & 0x7f);
      if (byte & 0x80) break;
    }
    return number;
  }

  numbersUntil(end: number): number[] {
    const numbers: number[] = [];
    while (this.at < Math.min(end, this.record.length)) numbers.push(this.number());
    return numbers;
  }
}
