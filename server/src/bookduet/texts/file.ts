import { open } from 'node:fs/promises';

import * as unzipper from 'unzipper';

import { decodeFb2Document } from '../../common/utils/fb2-encoding.utils';
import type { BookText } from './chapters';
import { type Files, readEpub } from './epub';
import { readFb2 } from './fb2';
import { NoWords } from './no-words';
import { elementsIn, nameOf, xmlOf } from './xml';

const MB = 1024 * 1024;
/** No honest book comes near these. One that isn't is not to fill the memory. An FB2 has its pictures in it. */
const LONGEST_FB2 = 256 * MB;
const LONGEST_EPUB = 64 * MB;

const ZIP = 'PK\u0003\u0004';
/** Any of these means that the book is locked to an account: Adobe's, Readium's or Apple's. */
const LOCKS = ['META-INF/rights.xml', 'META-INF/license.lcpl', 'META-INF/sinf.xml'];
/** Fonts hidden from copying. Anything else is a real lock. */
const HIDDEN_FONTS = ['http://www.idpf.org/2008/embedding', 'http://ns.adobe.com/pdf/enc#RC'];

/** Reads the text of the EPUB or FB2 at [path], whatever it is called. Throws [NoWords]. */
export async function readBook(path: string, language: string | null, longest = LONGEST_EPUB): Promise<BookText> {
  let text: BookText;
  try {
    text = (await startsWith(path, ZIP)) ? await readZip(path, language, longest) : readFb2(decodeFb2Document(await whole(path)).text, language);
  } catch (error) {
    throw error instanceof NoWords ? error : new NoWords('damaged', { cause: error });
  }
  if (text.chapters.length === 0) throw new NoWords('pictures');
  return text;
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

async function whole(path: string): Promise<Buffer> {
  await using file = await open(path);
  if ((await file.stat()).size > LONGEST_FB2) throw new NoWords('damaged', { cause: new Error('The file is too long') });
  return file.readFile();
}

async function startsWith(path: string, sign: string): Promise<boolean> {
  await using file = await open(path);
  const { buffer, bytesRead } = await file.read(Buffer.alloc(sign.length), 0, sign.length, 0);
  return buffer.subarray(0, bytesRead).toString('latin1') === sign;
}
