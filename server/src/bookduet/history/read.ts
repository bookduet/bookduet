import { eachFile, safely, type OneFile } from './files/unpack';
import { HistoryProblem, type FoundPast } from './files/found';
import type { Columns, Row } from './files/table';
import { readTable } from './files/table';
import { lookAt, readAs, type TableColumns, type TableLook } from './formats/any-table';
import type { Reading } from './formats/format';
import { FORMATS } from './formats/formats';

export interface FoundHistory {
  format: string;
  /** Whether a book in it that was never opened was bought. */
  buys: boolean;
  books: FoundPast[];
}

/** What is in a file: one history or several, or a table of which the reader has to say which column is what. */
export type InFile = { histories: FoundHistory[] } | { table: TableLook };

/** One that is in no format we know. */
export const ANY_TABLE = 'csv';

const TABLES = ['.csv', '.tsv'];

/**
 * Reads the file at `at`, which the reader called `name`, whatever it is: every format is shown every part of it, in
 * one go. A zip in the zip is put in `folder`. Throws a [HistoryProblem].
 */
export async function readHistory(at: string, name: string, folder: string): Promise<InFile> {
  const readings = FORMATS.map(({ id, buys, begin }) => ({ id, buys, reading: begin() }));
  let whole: OneFile | undefined;
  await eachFile(at, name, folder, async (file) => {
    if (file.isWhole) whole = file;
    await show(
      file,
      readings.map(({ reading }) => reading),
    );
  });
  const read = readings.map(({ id, buys, reading }) => ({ format: id, buys, books: reading.found() }));
  const histories = read.flatMap(({ books, ...history }) => (books?.length ? [{ ...history, books }] : []));
  if (histories.length > 0) return { histories: histories.sort((a, b) => b.books.length - a.books.length) };
  if (read.some(({ books }) => books !== null)) throw new HistoryProblem('empty');
  const lone = whole;
  const table = lone ? await safely(() => lookAt(lone.open())) : null;
  if (!table) throw new HistoryProblem('not-a-history');
  return { table };
}

/** Reads any table, with the columns the reader chose. */
export async function readAnyTable(at: string, folder: string, columns: TableColumns): Promise<FoundPast[]> {
  const books: FoundPast[] = [];
  await eachFile(at, at, folder, async (file) => {
    if (file.isWhole) books.push(...(await readAs(file.open(), columns)));
  });
  if (books.length === 0) throw new HistoryProblem('empty');
  return books;
}

async function show(file: OneFile, readings: readonly Reading[]): Promise<void> {
  if (TABLES.includes(file.kind) || file.isWhole) {
    let isTaken = false;
    await readTable(file.open(), (columns) => {
      const take = takersOf(columns, readings);
      isTaken = take !== undefined;
      return take;
    });
    if (isTaken) return;
  }
  for (const { other } of readings) await other?.(file.path, file.kind)?.(file.open());
}

function takersOf(columns: Columns, readings: readonly Reading[]): ((row: Row) => void) | undefined {
  const takers = readings.flatMap(({ table }) => table?.(columns) ?? []);
  return takers.length === 0 ? undefined : (row) => takers.forEach((take) => take(row));
}
