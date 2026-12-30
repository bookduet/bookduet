import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Readable } from 'node:stream';

import { problemOf, zipOf } from '../../../test/bookduet/history-files';
import { HistoryProblem } from './files/found';
import { bookOf, LIMITS } from './files/limits';
import { readTable, type Row } from './files/table';
import { Budget, eachFile } from './files/unpack';

const streamOf = (text: string | Buffer) => Readable.from([Buffer.from(text)]);

/** The columns and every row of a table. Null when it is none. */
async function tableOf(content: string | Buffer | Readable) {
  let columns: readonly string[] = [];
  const rows: string[][] = [];
  const isTable = await readTable(content instanceof Readable ? content : streamOf(content), ({ names }) => {
    columns = names;
    return (row: Row) => rows.push(names.map((_, at) => row.at(at)));
  });
  return isTable ? { columns, rows } : null;
}
const rowsOf = async (text: string) => (await tableOf(text))?.rows;

describe('A table', () => {
  it('may hold separators, lines and quotes in its cells', async () => {
    expect(await rowsOf('Title,Note\r\n"War, and Peace","one\ntwo ""three"""\r\nEmma,\r\n')).toEqual([
      ['War, and Peace', 'one\ntwo "three"'],
      ['Emma', ''],
    ]);
  });

  it.each([',', ';', '\t', '|'])('may be separated by %j', async (separator) => {
    const text = ['Title*Author', 'Чайка*Чехов', 'Emma*Austen'].join('\n').replaceAll('*', separator);
    expect((await tableOf(text))?.columns).toEqual(['Title', 'Author']);
  });

  it('is not misled by commas in titles, and says its separator itself', async () => {
    expect((await tableOf('Title;Stars\nWar, and Peace;4,5\nOne, Two, Three;3,5'))?.columns).toHaveLength(2);
    expect(await rowsOf('sep=;\nTitle;Author\nEmma;Austen, Jane')).toEqual([['Emma', 'Austen, Jane']]);
  });

  it('reads the same however its bytes come', async () => {
    const bytes = Buffer.from('Title,Note\r\n"Белая ""гвардия""","один\nдва"\r\nEmma,x');
    const whole = await tableOf(bytes);
    for (const size of [1, 2, 3, 7]) {
      const parts = Array.from({ length: Math.ceil(bytes.length / size) }, (_, at) => bytes.subarray(at * size, (at + 1) * size));
      expect(await tableOf(Readable.from(parts))).toEqual(whole);
    }
  });

  const russian = 'Название;Автор\nБелая гвардия;Михаил Булгаков\nЁлка;Чехов';
  const single = (encoding: string, text: string) => {
    const decoder = new TextDecoder(encoding);
    const bytes = new Map(Array.from({ length: 256 }, (_, byte) => [decoder.decode(Uint8Array.of(byte)), byte]));
    return Buffer.from([...text].map((letter) => bytes.get(letter)!));
  };
  it.each([
    ['UTF-8', Buffer.from(russian)],
    ['UTF-8 with a mark', Buffer.from(`\uFEFF${russian}`)],
    ['UTF-16LE', Buffer.from(russian, 'utf16le')],
    ['UTF-16LE with a mark', Buffer.from(`\uFEFF${russian}`, 'utf16le')],
    ['UTF-16BE', Buffer.from(russian, 'utf16le').swap16()],
    ...['windows-1251', 'koi8-r', 'ibm866'].map((name): [string, Buffer] => [name, single(name, russian)]),
  ])('is read in %s', async (_, bytes) => {
    const table = await tableOf(bytes);
    expect(table?.columns).toEqual(['Название', 'Автор']);
    expect(table?.rows[0]).toEqual(['Белая гвардия', 'Михаил Булгаков']);
  });

  it('is read as a French Excel writes it', async () => {
    const french = Buffer.from('Titre;Auteur\nÀ la recherche du temps perdu;Proust\nLe père Goriot;Balzac', 'latin1');
    expect((await tableOf(french))?.rows.map(([title]) => title)).toEqual(['À la recherche du temps perdu', 'Le père Goriot']);
  });

  it('keeps its good rows when others are broken', async () => {
    expect(await rowsOf('Title,Author,Stars\nEmma\n\n,,\nA,B,3,4,5\nThe "Good" Soldier,Ford,4\n"The "Good" Soldier",Ford,5\n')).toEqual([
      ['Emma', '', ''],
      ['A', 'B', '3'],
      ['The "Good" Soldier', 'Ford', '4'],
      ['The "Good" Soldier', 'Ford', '5'],
    ]);
  });

  it('loses what Excel leaves behind', async () => {
    expect(await rowsOf('My books\n\nTitle,ISBN,Date,,\nEmma,"=""9780141439587""",#N/A,,\n\u00A0Чайка ,="",NULL,,\n')).toEqual([
      ['Emma', '9780141439587', ''],
      ['Чайка', '', ''],
    ]);
  });

  it('is not a picture or an empty file', async () => {
    for (const content of [Buffer.alloc(100), '', '\n\n']) expect(await tableOf(content)).toBeNull();
  });

  it('is damaged when a cell has no end', async () => {
    const text = `Title,Author\n"${'x'.repeat(5_000_000)}`;
    expect(await problemOf(tableOf(text))).toBe('damaged');
  });

  it('is refused when it never ends', async () => {
    const lines = 'ab,c\n'.repeat(20_000);
    const endless = Readable.from(
      (function* () {
        for (;;) yield Buffer.from(lines);
      })(),
    );
    expect(await problemOf(tableOf(endless))).toBe('too-large');
  });

  it('holds no more books than anybody read', () => {
    const books = new Map<string, number>();
    for (let at = 0; at < LIMITS.books; at++) bookOf(books, `${at}`, () => 0);
    expect(() => bookOf(books, 'another', () => 0)).toThrow(HistoryProblem);
  });
});

describe('A file', () => {
  let folder: string;
  beforeEach(async () => (folder = await mkdtemp(join(tmpdir(), 'history-'))));
  afterEach(() => rm(folder, { recursive: true }));

  const seen = async (content: Buffer, name = 'a.zip', reads = true) => {
    const at = join(folder, 'file');
    await writeFile(at, content);
    const files: Record<string, string> = {};
    await eachFile(at, name, folder, async ({ path, open }) => {
      files[path] = reads ? Buffer.concat((await open().toArray()) as Buffer[]).toString() : '';
    });
    return files;
  };

  it('shows everything in it, also in a zip in the zip', async () => {
    const inner = await zipOf({ 'Книга.csv': 'x' });
    expect(await seen(await zipOf({ 'Kindle/a.csv': '1', 'in.zip': inner, 'b.csv': '2' }))).toEqual({
      'a.zip/Kindle/a.csv': '1',
      'a.zip/in.zip/Книга.csv': 'x',
      'a.zip/b.csv': '2',
    });
    expect(await seen(Buffer.from('text'), 'a.csv')).toEqual({ 'a.csv': 'text' });
  });

  it('shows the next one when nobody read this one to its end', async () => {
    const files = await seen(await zipOf({ 1: 'x'.repeat(100_000), 2: 'y' }), 'a', false);
    expect(Object.keys(files)).toEqual(['a/1', 'a/2']);
  });

  it('is damaged when only half of it was downloaded', async () => {
    const whole = await zipOf({ 'a.csv': Buffer.from(Array.from({ length: 100_000 }, (_, at) => (at * 31) % 251)) });
    expect(await problemOf(seen(whole.subarray(0, whole.length / 2)))).toBe('damaged');
  });

  it('stops when it unpacks to more than there is room for', async () => {
    const zeros = Readable.from(
      (function* () {
        for (;;) yield Buffer.alloc(100_000);
      })(),
    );
    expect(await problemOf(new Budget(1_000_000).over(zeros).toArray())).toBe('too-large');
    const many = new Budget(1, 3);
    for (let time = 0; time < 3; time++) many.file();
    expect(() => many.file()).toThrow(HistoryProblem);
  });
});
