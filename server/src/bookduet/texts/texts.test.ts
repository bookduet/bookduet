import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { TextReader, Uint8ArrayWriter, ZipWriter } from '@zip.js/zip.js';

import type { BookText } from './chapters';
import { readApart } from './apart';
import { readEpub } from './epub';
import { readFb2 } from './fb2';
import { keyOf } from '../made/names';
import { readBook } from './file';
import { sentencesIn } from './sentences';
import { withoutNames } from './xml';

type Chapters = (string | null)[][];
const rules = JSON.parse(readFileSync(join(__dirname, '../../../../docs/bookduet/rules/texts.json'), 'utf8')) as {
  fb2: { of: string; book: string; chapters: Chapters; paragraphs?: number[][] }[];
  epub: { of: string; files: Record<string, string>; chapters: Chapters; paragraphs?: number[][] }[];
  kindle: { of: string; sample: string; digest: string; paragraphs: number[] }[];
};
const SAMPLES = join(__dirname, '../../../../android/bookduet/test-resources/samples');

const CONTAINER = '<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>';
const told = ({ chapters }: BookText) => chapters.map(({ title, sentences }) => [title, ...sentences]);

describe('The text of a book', () => {
  let folder: string;
  beforeAll(async () => {
    folder = await mkdtemp(join(tmpdir(), 'texts-'));
  });
  afterAll(() => rm(folder, { recursive: true }));

  const file = async (content: string | Uint8Array) => {
    const path = join(folder, 'book');
    await writeFile(path, content);
    return path;
  };
  const zip = async (files: Record<string, string>) => {
    const writer = new ZipWriter(new Uint8ArrayWriter());
    for (const [name, text] of Object.entries(files)) await writer.add(name, new TextReader(text));
    return file(await writer.close());
  };
  const why = (path: Promise<string>) => path.then((at) => readBook(at, null)).catch((error: { why: string }) => error.why);

  it.each(rules.fb2)('of an FB2: $of', ({ book, chapters, paragraphs }) => {
    const read = readFb2(book, null);
    expect(told(read)).toEqual(chapters);
    for (const one of read.chapters) expect(one.paragraphs.reduce((sum, many) => sum + many, 0)).toBe(one.sentences.length);
    if (paragraphs) expect(read.chapters.map((one) => one.paragraphs)).toEqual(paragraphs);
  });

  it.each(rules.epub)('of an EPUB: $of', async ({ files, chapters, paragraphs }) => {
    const all: Record<string, string> = { 'META-INF/container.xml': CONTAINER, ...files };
    const read = await readEpub((path) => Promise.resolve(path in all ? Buffer.from(all[path]) : null), null);
    expect(told(read)).toEqual(chapters);
    if (paragraphs) expect(read.chapters.map((one) => one.paragraphs)).toEqual(paragraphs);
    expect(read.language).toBe('en');
  });

  it.each(rules.kindle)('of a Kindle book: $of', async ({ sample, digest, paragraphs }) => {
    const { chapters } = await readBook(join(SAMPLES, sample), null);
    expect(keyOf('anna', chapters)).toBe(digest);
    expect(chapters.map((one) => one.paragraphs.length)).toEqual(paragraphs);
  });

  it('is found by what a file is, not by its name', async () => {
    const [{ book, chapters }] = rules.fb2;
    expect(told(await readBook(await file(book), null))).toEqual(chapters);
    expect(told(await readBook(await zip({ 'book.fb2': book }), 'en'))).toEqual(chapters);
    const [epub] = rules.epub;
    expect(told(await readBook(await zip({ 'META-INF/container.xml': CONTAINER, ...epub.files }), null))).toEqual(epub.chapters);
  });

  it('is found without the pictures of an FB2, however many of them have no end', () => {
    const picture = '<binary id="a">AAAA</binary>';
    const started = Date.now();
    const text = `<FictionBook>${picture}<body><p>Нет.</p><section><p>Одно.</p></section></body>${picture}${'<binary '.repeat(300_000)}`;
    expect(told(readFb2(text, 'ru'))).toEqual([[null, 'Одно.']]);
    expect(Date.now() - started).toBeLessThan(5_000);
  });

  it('is not read further than any honest book goes', async () => {
    const book = (times: number) =>
      `<package><manifest><item id="a" href="a.html" media-type="text/html"/></manifest><spine>${'<itemref idref="a"/>'.repeat(times)}</spine></package>`;
    const read = async (times: number) => {
      const files = { 'META-INF/container.xml': CONTAINER, 'OPS/book.opf': book(times), 'OPS/a.html': `<p>More.</p><!--${' '.repeat(5000)}-->` };
      return readBook(await zip(files), null, 20_000);
    };
    expect(told(await read(2))).toEqual([[null, 'More.', 'More.']]);
    await expect(read(5)).rejects.toMatchObject({ why: 'damaged', cause: { message: 'The file is too long' } });
  });

  it('is read in a thread that can be given up', async () => {
    const [{ book, chapters }] = rules.fb2;
    const path = await file(book);
    const [read, late] = await Promise.allSettled([readApart(path, null), readApart(path, null, 1)]);
    expect(read).toMatchObject({ status: 'fulfilled' });
    expect(told((read as PromiseFulfilledResult<BookText>).value)).toEqual(chapters);
    expect(late).toMatchObject({ status: 'rejected', reason: { why: 'damaged', cause: { name: 'BookTextError' } } });
    await expect(readApart(join(folder, 'gone'), null)).rejects.toMatchObject({ why: 'damaged', cause: { name: 'Error' } });
  });

  it('waits for a few others, not for many', async () => {
    const path = await file(rules.fb2[0].book);
    const asked = await Promise.allSettled(Array.from({ length: 6 }, () => readApart(path, null)));
    expect(asked.map(({ status }) => status)).toEqual([...Array<string>(5).fill('fulfilled'), 'rejected']);
    expect(asked[5]).toMatchObject({ reason: { status: 503 } });
    expect(told(await readApart(path, null))).toEqual(rules.fb2[0].chapters);
  });

  it('ends a sentence where the phone does, also with a letter that nobody sees', () => {
    expect(sentencesIn('Mr.\uFEFF Holmes came.', 'en')).toHaveLength(2);
    expect(sentencesIn('Mr.   Holmes came.', 'en')).toEqual(['Mr. Holmes came.']);
  });

  it('is taken apart soon when it is nothing but initials', () => {
    const begun = Date.now();
    expect(sentencesIn('A. '.repeat(100_000), 'en')).toHaveLength(752);
    expect(Date.now() - begun).toBeLessThan(5000);
  });

  it('knows letters by the names that HTML has for them', () => {
    expect(withoutNames('&laquo;A&nbsp;&amp;&nbsp;B&raquo;')).toBe('«A\u00A0&amp;\u00A0B»');
  });

  it('is not there in a book that is locked, broken or without words', async () => {
    const files = { 'META-INF/container.xml': CONTAINER, ...rules.epub[1].files };
    const encrypted = (way: string) => `<encryption><EncryptedData><EncryptionMethod Algorithm="${way}"/></EncryptedData></encryption>`;
    expect(await why(zip({ ...files, 'META-INF/rights.xml': '<rights/>' }))).toBe('locked');
    expect(await why(zip({ ...files, 'META-INF/encryption.xml': encrypted('aes') }))).toBe('locked');
    expect(await why(zip({ ...files, 'META-INF/encryption.xml': encrypted('http://www.idpf.org/2008/embedding') }))).toMatchObject({
      language: 'en',
    });
    expect(await why(zip({ 'a.txt': 'Text' }))).toBe('damaged');
    expect(await why(file('PK\u0003\u0004 and no more'))).toBe('damaged');
    expect(await why(zip({ ...files, 'OPS/a.html': '<html><img src="a.png"/></html>' }))).toBe('pictures');
    expect(await why(zip({ ...files, 'OPS/book.opf': '<package/>' }))).toBe('damaged');
    expect(await why(zip({ 'META-INF/container.xml': CONTAINER }))).toBe('damaged');
    expect(await why(Promise.resolve(join(folder, 'gone')))).toBe('damaged');
  });
});
