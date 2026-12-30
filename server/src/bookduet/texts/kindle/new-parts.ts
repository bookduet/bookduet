import { isOfLinks, type Starts } from '../documents';
import { withoutEscapes } from '../xml';
import type { Part } from './kindle';
import type { KindleFile } from './kindle-file';
import { NOTHING, part } from './records';
import type { Entry } from './table';

// The newer kind: files as in an EPUB, each cut into a frame and what goes into it.

interface Piece {
  into: number;
  number: number;
  from: number;
  length: number;
}

interface Frame {
  start: number;
  length: number;
  inside: Piece[];
}

interface Chapter {
  title: string;
  /** The element that it starts at, by one of its attributes. */
  start?: { attribute: string; value: string };
}

// Where the header has the numbers of the tables.
const CHAPTERS_AT = 244;
const PIECES_AT = 248;
const FRAMES_AT = 252;
const GUIDE_AT = 260;

// What the numbers in the tables are about.
const COUNT = 1;
const LABEL = 3;
const NUMBER = 4;
const POSITION = 6;

/** How far from the start of a chapter there may be a name for it. */
const FAR = 64 * 1024;

/** As the page looks for where a link leads: at the first name that follows. */
const NAMED = /\s(id|name|aid)\s*=\s*['"]([^'"]*)['"]/i;

export async function newParts(book: KindleFile): Promise<Iterable<Part>> {
  const bytes = await book.bytes();
  const frames = await framesOf(book, bytes.length);
  const chapters = await chaptersOf(book, bytes, frames);
  const guide = (await book.table(GUIDE_AT))?.entries.find(({ name }) => name.toLowerCase().split(' ').includes('toc'));
  const contents = guide && (first(guide, POSITION) ?? first(guide, LABEL));
  return partsOf(book, bytes, frames, chapters, contents);
}

/** One after the other, for all of a thick book twice is much. */
function* partsOf(book: KindleFile, bytes: Buffer, frames: Frame[], chapters: Map<number, Chapter[]>, contents: number | undefined): Generator<Part> {
  for (const frame of frames) {
    const { inside } = frame;
    const here = inside.flatMap(({ number }) => chapters.get(number) ?? []);
    const text = book.text(putTogether(bytes, frame));
    yield {
      text,
      isSkipped: inside.length === 0 || (inside.some(({ number }) => number === contents) && isOfLinks(text)),
      starts: startsOf(here),
      title: here.find(({ start }) => !start)?.title,
    };
  }
}

function startsOf(chapters: Chapter[]): Starts {
  const starts = new Map<string, Map<string, string>>();
  for (const { title, start } of chapters) {
    if (!start) continue;
    const { attribute, value } = start;
    starts.set(attribute, (starts.get(attribute) ?? new Map<string, string>()).set(value, title));
  }
  return starts;
}

async function framesOf(book: KindleFile, longest: number): Promise<Frame[]> {
  const frames = await book.table(FRAMES_AT);
  if (!frames) throw new Error('No frames');
  const pieces = ((await book.table(PIECES_AT))?.entries ?? []).map((entry): Piece => {
    const [from, length] = placeOf(entry);
    const into = entry.name.trim();
    if (!/^[+-]?\d+$/.test(into)) throw new Error('A piece goes nowhere');
    return { into: Number(into), number: first(entry, NUMBER) ?? NOTHING, from, length };
  });
  const places = frames.entries.map(placeOf);
  // Together they are the text, and no part of it is in two of them.
  if (sum(places.map(([, length]) => ({ length }))) + sum(pieces) > longest) throw new Error('Longer than the text');
  let next = 0;
  return frames.entries.map((entry, index) => {
    const [start, length] = places[index];
    const inside = pieces.slice(next, next + (first(entry, COUNT) ?? 0));
    next += inside.length;
    return { start, length, inside };
  });
}

/** By the number of the piece they start in. */
async function chaptersOf(book: KindleFile, bytes: Buffer, frames: Frame[]): Promise<Map<number, Chapter[]>> {
  const chapters = new Map<number, Chapter[]>();
  const table = await book.table(CHAPTERS_AT);
  const pieces = new Map(
    frames.flatMap(({ start, length, inside }) =>
      inside.map((piece) => [piece.number, { start: start + length + piece.from, length: piece.length }]),
    ),
  );
  for (const entry of table?.entries ?? []) {
    const [number, offset] = entry.numbers.get(POSITION) ?? [];
    const piece = pieces.get(number);
    const title = withoutEscapes(table!.labels.get(first(entry, LABEL) ?? NOTHING) ?? '').trim();
    if (!piece || offset === undefined || !title) continue;
    const { start, length } = piece;
    const rest = offset < length ? book.text(part(bytes, start + offset, Math.min(length - offset, FAR))) : '';
    const [, attribute, value] = NAMED.exec(rest) ?? [];
    const chapter = attribute === undefined ? { title } : { title, start: { attribute: attribute.toLowerCase(), value } };
    chapters.set(number, [...(chapters.get(number) ?? []), chapter]);
  }
  return chapters;
}

function putTogether(bytes: Buffer, { start, length, inside }: Frame): Buffer {
  const text = Buffer.alloc(length + sum(inside));
  part(bytes, start, length).copy(text);
  let end = length;
  for (const piece of inside) {
    const at = piece.into - start;
    if (at < 0 || at > end) throw new Error('A piece goes nowhere');
    text.copyWithin(at + piece.length, at, end);
    part(bytes, start + length + piece.from, piece.length).copy(text, at);
    end += piece.length;
  }
  return text;
}

const sum = (pieces: { length: number }[]) => pieces.reduce((all, { length }) => all + length, 0);

const first = ({ numbers }: Entry, about: number): number | undefined => numbers.get(about)?.[0];

function placeOf({ numbers }: Entry): [number, number] {
  const [from, length] = numbers.get(POSITION) ?? [];
  if (length === undefined) throw new Error('It has no place');
  return [from, length];
}
