import type { Readable } from 'stream';

import { textOf } from './encoding';
import { HistoryProblem } from './found';
import { LIMITS } from './limits';

/** The columns of a table, whose names are the same in small and large letters. */
export class Columns {
  private readonly numbers: ReadonlyMap<string, number>;

  constructor(readonly names: readonly string[]) {
    this.numbers = new Map(names.map((name, at) => [name.toLowerCase(), at] as const).reverse());
  }

  has(...names: string[]): boolean {
    return names.every((name) => this.numbers.has(name.toLowerCase()));
  }

  numberOf(name: string): number | undefined {
    return this.numbers.get(name.toLowerCase());
  }
}

export class Row {
  constructor(
    private readonly columns: Columns,
    private readonly cells: readonly string[],
  ) {}

  /** Empty when there is no such column, or nothing in it. */
  at(column: string | number | null): string {
    const number = typeof column === 'string' ? this.columns.numberOf(column) : column;
    return cleaned(this.cells[number ?? -1] ?? '');
  }

  /** The first with something in it: names change from one year to the next. */
  any(...columns: string[]): string {
    return columns.map((column) => this.at(column)).find(Boolean) ?? '';
  }
}

type TakesRow = (row: Row) => void;

/**
 * Reads a table saved as text, whatever separates its cells, as it comes: a large file doesn't have to fit in memory.
 * `take` sees the columns and says who gets the rows, or nobody. False when this is no table.
 */
export async function readTable(content: Readable, take: (columns: Columns) => TakesRow | undefined): Promise<boolean> {
  const rows = new Rows(take);
  try {
    for await (const text of textOf(content)) {
      rows.read(text);
      if (rows.isOver) return rows.isTable;
    }
    rows.end();
    return rows.isTable;
  } finally {
    content.destroy();
  }
}

/** So much of the text is looked at to find what separates its cells. */
const START = 8 * 1024;
const ROWS_BEFORE_HEADER = 10;
const SEPARATORS = [',', ';', '\t', '|'];
/** Between two that are in every line alike, the one that makes more columns; more than this say nothing. */
const ENOUGH_COLUMNS = 4;

const NOTHINGS = new Set(['#N/A', '#REF!', '#VALUE!', '#NAME?', 'NULL', 'N/A', 'NOT AVAILABLE', 'NOT APPLICABLE', 'UNKNOWN']);

/** Without what a spreadsheet leaves around and in place of a value. */
export function cleaned(cell: string): string {
  const text = cell.trim();
  const value = /^="([^]*)"$/.exec(text)?.[1] ?? text;
  return NOTHINGS.has(value.toUpperCase()) ? '' : value;
}

/** The one that most of the first lines have, the same number of times in each. */
export function separatorOf(start: string): string {
  const lines = start.replace(/"[^"]*"/g, '').split(/\r\n|\n|\r/);
  const whole = (lines.length > 1 ? lines.slice(0, -1) : [start]).filter((line) => line.trim()).slice(0, ROWS_BEFORE_HEADER);
  const fit = (separator: string) => {
    const linesWith = new Map<number, number>();
    for (const line of whole) {
      const times = line.split(separator).length - 1;
      if (times > 0) linesWith.set(times, (linesWith.get(times) ?? 0) + 1);
    }
    return Math.max(0, ...[...linesWith].map(([times, alike]) => alike * ENOUGH_COLUMNS + Math.min(times, ENOUGH_COLUMNS - 1)));
  };
  return SEPARATORS.reduce((best, each) => (fit(each) > fit(best) ? each : best));
}

const filled = (row: readonly string[]) => row.filter((cell) => cell.trim()).length;

type Where = 'start' | 'plain' | 'quoted' | 'quote';

/**
 * The rows, as forgiving as a spreadsheet: a quote that doesn't start a cell is a letter, and a row may be shorter or
 * longer than the others. Rows with nothing in them are left out.
 */
class Rows {
  isTable = false;
  /** Whether nobody wants the rest. */
  isOver = false;
  private separator = '';
  /** The text before the separator is known. */
  private begin = '';
  private where: Where = 'start';
  private cells: string[] = [];
  private cell = '';
  /** Letters of a cell in quotes, also those that aren't kept. */
  private length = 0;
  private isUnclosed = false;
  private count = 0;
  private hasSeparatorRow = false;
  /** The first rows, until the one with the names of the columns is known. */
  private first: string[][] | null = [];
  private columns = new Columns([]);
  private take: TakesRow | undefined;

  constructor(private readonly choose: (columns: Columns) => TakesRow | undefined) {}

  read(text: string): void {
    if (this.separator) return this.split(text);
    this.begin += text;
    if (this.begin.length >= START) this.start();
  }

  end(): void {
    if (!this.separator) this.start();
    if (this.isOver) return;
    if (this.where === 'quoted') this.isUnclosed = true;
    if (this.cells.length > 0 || this.where !== 'start') this.endRow();
    if (this.first) this.header();
    // Only here does a table say that it is damaged: many are looked at that nobody wants.
    if (this.take && this.isUnclosed) throw new HistoryProblem('damaged', new Error('a cell without an end'));
  }

  private start(): void {
    const start = this.begin.slice(0, START);
    if (start.includes('\0')) {
      this.isOver = true;
      return;
    }
    const said = /^sep=(.)\s*$/i.exec(start.split(/\r\n|\n|\r/, 1)[0]);
    this.hasSeparatorRow = !!said;
    this.separator = said?.[1] ?? separatorOf(start);
    this.split(this.begin);
    this.begin = '';
  }

  private split(text: string): void {
    let at = 0;
    while (at < text.length && !this.isOver) {
      if (this.where === 'start') at = this.startCell(text, at);
      else if (this.where === 'plain') at = this.plain(text, at);
      else if (this.where === 'quoted') at = this.quoted(text, at);
      else at = this.afterQuote(text, at);
    }
  }

  private startCell(text: string, at: number): number {
    const isQuoted = text[at] === '"';
    this.length = 0;
    this.where = isQuoted && !this.isUnclosed ? 'quoted' : 'plain';
    return isQuoted ? at + 1 : at;
  }

  private plain(text: string, from: number): number {
    let to = from;
    while (to < text.length && text[to] !== this.separator && text[to] !== '\n') to++;
    this.add(text, from, to);
    if (to === text.length) return to;
    if (text[to] === this.separator) this.endCell();
    else this.endRow();
    return to + 1;
  }

  private quoted(text: string, from: number): number {
    const quote = text.indexOf('"', from);
    const to = quote < 0 ? text.length : quote;
    const room = LIMITS.cell - this.length;
    if (to - from > room) {
      this.isUnclosed = true;
      this.where = 'plain';
      this.add(text, from, from + room);
      return from + room + 1;
    }
    this.add(text, from, to);
    this.length += to - from;
    if (quote < 0) return to;
    this.where = 'quote';
    return to + 1;
  }

  /** What a quote in a cell in quotes is, which only the next letter tells. */
  private afterQuote(text: string, at: number): number {
    const next = text[at];
    if (next === this.separator || next === '\n' || next === '\r') {
      this.where = 'plain';
      return at;
    }
    this.where = 'quoted';
    this.length++;
    this.add('"', 0, 1);
    // Somebody may have written a quote by hand: "The "Good" Soldier".
    return next === '"' ? at + 1 : at;
  }

  private add(text: string, from: number, to: number): void {
    const room = LIMITS.letters - this.cell.length;
    if (room > 0 && to > from) this.cell += text.slice(from, Math.min(to, from + room));
  }

  private endCell(): void {
    if (this.cells.length < LIMITS.columns) this.cells.push(this.cell.endsWith('\r') ? this.cell.slice(0, -1) : this.cell);
    this.cell = '';
    this.where = 'start';
  }

  private endRow(): void {
    this.endCell();
    if (++this.count > LIMITS.rows) throw new HistoryProblem('too-large');
    const { cells } = this;
    this.cells = [];
    if (filled(cells) === 0) return;
    if (this.hasSeparatorRow) {
      this.hasSeparatorRow = false;
    } else if (this.first) {
      this.first.push(cells);
      if (this.first.length === ROWS_BEFORE_HEADER) this.header();
    } else {
      this.take?.(new Row(this.columns, cells));
    }
  }

  /** Finds the names of the columns. A title or a date may stand above the table. */
  private header(): void {
    const first = this.first ?? [];
    this.first = null;
    if (first.length === 0) return;
    const fullest = Math.max(...first.map(filled));
    const header = first.findIndex((row) => filled(row) * 2 > fullest);
    const names = first[header].map(cleaned);
    while (names.at(-1) === '') names.pop();
    this.isTable = true;
    this.columns = new Columns(names);
    this.take = this.choose(this.columns);
    if (!this.take) this.isOver = true;
    for (const cells of first.slice(header + 1)) this.take?.(new Row(this.columns, cells));
  }
}
