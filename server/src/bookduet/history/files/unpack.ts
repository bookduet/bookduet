import { createReadStream, createWriteStream } from 'fs';
import { extname, join } from 'path';
import { Transform, type Readable } from 'stream';
import { pipeline } from 'stream/promises';

import { HistoryProblem } from './found';
import { LIMITS } from './limits';

/** One file of a history. Each call of `open` reads it from the start. */
export interface OneFile {
  path: string;
  /** With its dot, in small letters. */
  kind: string;
  /** Whether it is what the reader chose, and not a part of it. */
  isWhole: boolean;
  open: () => Readable;
}

const ZIP_START = Buffer.from([0x50, 0x4b, 3, 4]);
/** Files of these kinds are never looked at for being a zip: Amazon puts thousands of them in one. */
const TEXTS = ['.csv', '.json', '.txt', '.tsv'];

/** Counts what is taken out of the file, over all its parts, and stops when it is too much. */
export class Budget {
  constructor(
    private bytes = LIMITS.bytes,
    private files = LIMITS.files,
  ) {}

  file(): void {
    if (--this.files < 0) throw new HistoryProblem('too-large');
  }

  over(content: Readable): Readable {
    const meter = new Transform({
      transform: (chunk: Buffer, _, done) => {
        this.bytes -= chunk.length;
        if (this.bytes < 0) done(new HistoryProblem('too-large'));
        else done(null, chunk);
      },
    });
    content.on('error', (error) => meter.destroy(error));
    meter.on('close', () => content.destroy());
    return content.pipe(meter);
  }
}

/**
 * Shows every file in the one at `at`, with its path: those in a zip, also in a zip inside it, or the file itself when
 * it isn't one. A zip in the zip is put in `folder`, which is the caller's to delete.
 */
export async function eachFile(
  at: string,
  name: string,
  folder: string,
  visit: (file: OneFile) => Promise<void>,
  budget = new Budget(),
): Promise<void> {
  let unpacked = 0;
  const show = async (path: string, name: string, depth: number): Promise<void> => {
    const { Open } = await import('unzipper');
    const { files } = await Open.file(path);
    for (const entry of files) {
      if (entry.type !== 'File') continue;
      budget.file();
      const file: OneFile = { path: `${name}/${entry.path}`, kind: kindOf(entry.path), isWhole: false, open: () => budget.over(entry.stream()) };
      if (TEXTS.includes(file.kind) || !(await isZip(file.open()))) await visit(file);
      else if (depth + 1 < LIMITS.depth) {
        const inner = join(folder, `${++unpacked}.zip`);
        await pipeline(file.open(), createWriteStream(inner));
        await show(inner, file.path, depth + 1);
      }
    }
  };
  await safely(async () => {
    const open = () => createReadStream(at);
    if (await isZip(open())) await show(at, name, 0);
    else await visit({ path: name, kind: kindOf(name), isWhole: true, open: () => budget.over(open()) });
  });
}

const kindOf = (path: string) => extname(path).toLowerCase();

async function isZip(content: Readable): Promise<boolean> {
  let start: Buffer = Buffer.alloc(0);
  for await (const chunk of content as AsyncIterable<Buffer>) {
    start = Buffer.concat([start, chunk]);
    if (start.length >= ZIP_START.length) break;
  }
  return start.subarray(0, ZIP_START.length).equals(ZIP_START);
}

/** Anything a file can do wrong becomes a [HistoryProblem]. */
export async function safely<T>(read: () => Promise<T>): Promise<T> {
  try {
    return await read();
  } catch (error) {
    throw error instanceof HistoryProblem ? error : new HistoryProblem('damaged', error);
  }
}
