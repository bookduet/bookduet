import { Uint8ArrayReader, Uint8ArrayWriter, ZipWriter } from '@zip.js/zip.js';

import { HistoryProblem, type HistoryFault } from '../../src/bookduet/history/files/found';

/** A zip with these files. */
export async function zipOf(files: Record<string, string | Buffer>): Promise<Buffer> {
  const zip = new ZipWriter(new Uint8ArrayWriter());
  for (const [name, content] of Object.entries(files)) await zip.add(name, new Uint8ArrayReader(new Uint8Array(Buffer.from(content))));
  return Buffer.from(await zip.close());
}

/** Why this went wrong. */
export async function problemOf(doing: Promise<unknown>): Promise<HistoryFault | undefined> {
  try {
    await doing;
  } catch (error) {
    if (error instanceof HistoryProblem) return error.why;
    throw error;
  }
  return undefined;
}
