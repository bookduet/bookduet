import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { readApart } from '../apart';
import { readBook } from '../file';
import type { NoWords } from '../no-words';

const SAMPLES = join(__dirname, '../../../../../android/bookduet/test-resources/samples');

describe('A Kindle book', () => {
  let folder: string;
  beforeAll(async () => {
    folder = await mkdtemp(join(tmpdir(), 'kindle-'));
  });
  afterAll(() => rm(folder, { recursive: true }));

  const read = async (book: Buffer) => {
    const path = join(folder, 'book');
    await writeFile(path, book);
    return readBook(path, null);
  };
  const said = async (book: Buffer) => (await read(book)).chapters.flatMap(({ sentences }) => sentences);
  const why = (book: Buffer) =>
    read(book).then(
      () => null,
      (error: NoWords) => error.why,
    );

  /** One of the old kind, with a text that isn't packed. */
  const old = (text: Buffer, letters = 65001) => {
    const head = Buffer.alloc(132);
    const pages = Array.from({ length: Math.ceil(text.length / 4096) }, (_, page) => text.subarray(page * 4096, (page + 1) * 4096));
    head.writeUInt16BE(1, 0);
    head.writeUInt16BE(pages.length, 8);
    head.write('MOBI', 16);
    head.writeUInt32BE(letters, 28);
    head.writeUInt32BE(6, 36);
    const records = [head, ...pages];
    const list = Buffer.alloc(78 + records.length * 8);
    list.write('BOOKMOBI', 60);
    list.writeUInt16BE(records.length, 76);
    let at = list.length;
    for (const [index, record] of records.entries()) {
      list.writeUInt32BE(at, 78 + index * 8);
      at += record.length;
    }
    return Buffer.concat([list, ...records]);
  };

  it.each(['alice.azw3', 'alice.mobi'])('says what language it is in: %s', async (name) => {
    expect((await read(await readFile(join(SAMPLES, name)))).language).toBe('en');
  });

  it('is cut where a page ends, and has the letters of its time', async () => {
    expect(await said(old(Buffer.from('<p>One.</p><mbp:pagebreak/><p>Two.</p>')))).toEqual(['One.', 'Two.']);
    expect(await said(old(Buffer.from('<p>Caf\xe9 \x93A\x94.</p>', 'latin1'), 1252))).toEqual(['Café “A”.']);
  });

  it('leaves out a list of its chapters, but not a text that is on one page with it', async () => {
    const TEXT_AT = 250;
    const contents = `<p><a filepos=0000000${TEXT_AT}>First</a></p><p><a filepos=9999999999>Nowhere</a></p>`;
    const book = (between: string, text: string) =>
      old(Buffer.from(`<guide><reference type="toc" filepos=0000000090 /></guide>${contents}${between}`.padEnd(TEXT_AT) + `<p>${text}</p>`));
    expect((await read(book('<mbp:pagebreak/>', 'The text.'))).chapters).toEqual([{ title: 'First', sentences: ['The text.'], paragraphs: [1] }]);
    const long = await read(book('', 'And so on, for a while. '.repeat(9)));
    expect(long.chapters.map(({ title, sentences }) => [title, sentences.length])).toEqual([
      [null, 2],
      ['First', 9],
    ]);
  });

  it('has titles with a space where a line or a picture parts two words', async () => {
    const LINK = '<a filepos=0000000300>Chapter<center>One</center>of<img src="a.png"/>two</a>';
    const contents = `<guide><reference type="toc" filepos=0000000000 /></guide>${LINK}<mbp:pagebreak/>`.padEnd(300);
    expect((await read(old(Buffer.from(`${contents}<p>The text.</p>`)))).chapters).toMatchObject([{ title: 'Chapter One of two' }]);
  });

  it('has the letters that Android has for bytes without one', async () => {
    expect(await said(old(Buffer.from('<p>A\x9d.</p>', 'latin1'), 1252))).toEqual(['A\x9d.']);
  });

  it('is read page after page without keeping them all', { timeout: 120_000 }, async () => {
    const path = join(folder, 'book');
    await writeFile(path, old(Buffer.from(`<p>${'And so on, for a while. '.repeat(100)}</p><mbp:pagebreak/>`.repeat(1500))));
    expect((await readApart(path, 'en', 110_000)).chapters[0].sentences).toHaveLength(1500 * 100);
  });

  it.each([
    ['locked', '\xEADRMION\xEE and more'],
    ['format', 'CONT\x02 and more'],
    ['format', 'TPZ0 and more'],
    ['damaged', `${' '.repeat(60)}TEXtREAd`],
    ['damaged', ''],
  ])('may be of a kind that nobody can read: %s, %j', async (reason, start) => {
    expect(await why(Buffer.from(start, 'latin1'))).toBe(reason);
  });

  it('is not there when it is locked', async () => {
    const book = await readFile(join(SAMPLES, 'alice.azw3'));
    book[book.readUInt32BE(78) + 13] = 2;
    expect(await why(book)).toBe('locked');
  });

  it.each(['alice.azw3', 'alice.mobi'])('is no worse than damaged, whatever is wrong in it: %s', { timeout: 120_000 }, async (name) => {
    const whole = await readFile(join(SAMPLES, name));
    const cut = Array.from({ length: 12 }, (_, part) => whole.subarray(0, Math.floor((whole.length * part) / 12)));
    const changed = Array.from({ length: Math.floor(6000 / 97) }, (_, step) => {
      const book = Buffer.from(whole);
      book[step * 97] ^= 0xff;
      return book;
    });
    const found = new Set<string | null>();
    for (const book of [...cut, ...changed]) found.add(await why(book));
    expect([...found].filter((one) => ![null, 'damaged', 'locked', 'pictures'].includes(one))).toEqual([]);
    expect(found).toContain('damaged');
  });

  it('is not held up by tags that never end', async () => {
    const started = Date.now();
    for (const tag of ['<pagebreak', '<a filepos=1', '<reference ']) {
      expect((await said(old(Buffer.from(`<p>One.</p>${tag.repeat(60_000)}`))))[0]).toBe('One.');
    }
    expect(Date.now() - started).toBeLessThan(20_000);
  });
});
