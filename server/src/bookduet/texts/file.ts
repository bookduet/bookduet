import { type FileHandle, open } from 'node:fs/promises';

import * as unzipper from 'unzipper';

import { decodeFb2Document } from '../../common/utils/fb2-encoding.utils';
import type { BookText } from './chapters';
import { type Files, readEpub } from './epub';
import { readFb2 } from './fb2';
import { readKindle } from './kindle/kindle';
import { NoWords } from './no-words';
import { elementsIn, nameOf, xmlOf } from './xml';

const MB = 1024 * 1024;
/** No honest book comes near these. One that isn't is not to fill the memory. An FB2 has its pictures in it. */
const LONGEST_FB2 = 256 * MB;
const LONGEST_EPUB = 64 * MB;

const ZIP = 'PK\u0003\u0004';
const KINDLE = 'BOOKMOBI';
const KINDLE_AT = 60;
/** KFX and Topaz, which Amazon alone can read. */
const OTHER_KINDLES = ['CONT', 'TPZ'];
const LOCKED_KINDLE = 'DRMION';
const FB2 = /<(?:\w+:)?FictionBook/;
/** Any of these means that the book is locked to an account: Adobe's, Readium's or Apple's. */
const LOCKS = ['META-INF/rights.xml', 'META-INF/license.lcpl', 'META-INF/sinf.xml'];
/** Fonts hidden from copying. Anything else is a real lock. */
const HIDDEN_FONTS = ['http://www.idpf.org/2008/embedding', 'http://ns.adobe.com/pdf/enc#RC'];

/** Reads the text of the EPUB, FB2, AZW3 or MOBI at [path], whatever it is called. Throws [NoWords]. */
export async function readBook(path: string, language: string | null, longest = LONGEST_EPUB): Promise<BookText> {
  let text: BookText;
  try {
    await using file = await open(path);
    if ((await signOf(file, 0, ZIP.length)) === ZIP) text = await readZip(path, language, longest);
    else if ((await signOf(file, KINDLE_AT, KINDLE.length)) === KINDLE) text = await readKindle(file, language);
    else text = await readPlain(file, language);
  } catch (error) {
    throw error instanceof NoWords ? error : new NoWords('damaged', { cause: error });
  }
  if (text.chapters.length === 0) throw new NoWords('pictures');
  return text;
}

async function readPlain(file: FileHandle, language: string | null): Promise<BookText> {
  const sign = await signOf(file, 0, 8);
  if (sign.includes(LOCKED_KINDLE)) throw new NoWords('locked');
  if (OTHER_KINDLES.some((other) => sign.startsWith(other))) throw new NoWords('format');
  const { text } = decodeFb2Document(await whole(file));
  const book = readFb2(text, language);
  if (book.chapters.length === 0 && !FB2.test(text)) throw new NoWords('damaged', { cause: new Error('It is no FB2') });
  return book;
}

async function readZip(path: string, language: string | null, longest: number): Promise<BookText> {
  const { files } = await unzipper.Open.file(path);
  const all = new Map(files.map((file) => [file.path, file]));
  // Of all that is read, for a book can name one document many times.
  let left = longest;
  const read: Files = async (name) => {
    const file = all.get(name);
    if (!file) return null;
    const bytes = await unpacked(file, left);
    left -= bytes.length;
    return bytes;
  };
  if (!all.has('META-INF/container.xml')) {
    const book = files.find((file) => /\.fb2$/i.test(file.path));
    if (!book) throw new NoWords('damaged');
    return readFb2(decodeFb2Document(await unpacked(book, LONGEST_FB2)).text, language);
  }
  const locked = await read('META-INF/encryption.xml');
  const ways = locked ? [...elementsIn(xmlOf(locked.toString()))].filter((one) => nameOf(one) === 'EncryptionMethod') : [];
  if (LOCKS.some((name) => all.has(name)) || ways.some(({ attribs }) => !HIDDEN_FONTS.includes(attribs?.Algorithm ?? '')))
    throw new NoWords('locked');
  return readEpub(read, language);
}

/** What a zip says about the size of a file in it need not be true. */
async function unpacked(file: unzipper.File, most: number): Promise<Buffer> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of file.stream() as AsyncIterable<Buffer>) {
    size += chunk.length;
    if (size > most) throw new NoWords('damaged', { cause: new Error('The file is too long') });
    chunks.push(chunk);
  }
  return Buffer.concat(chunks, size);
}

async function whole(file: FileHandle): Promise<Buffer> {
  if ((await file.stat()).size > LONGEST_FB2) throw new NoWords('damaged', { cause: new Error('The file is too long') });
  return file.readFile();
}

async function signOf(file: FileHandle, at: number, length: number): Promise<string> {
  const { buffer, bytesRead } = await file.read(Buffer.alloc(length), 0, length, at);
  return buffer.toString('latin1', 0, bytesRead);
}
