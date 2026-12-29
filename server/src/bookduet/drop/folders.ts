import { readdir, stat } from 'node:fs/promises';
import { basename, dirname, extname, join, resolve } from 'node:path';

import { isInsideRoot } from '../../common/utils/file-move.utils';
import { isIgnoredDockEntryName } from '../../modules/book-dock/book-dock-ignored-entries';
import { classifyFile, isAudioFormat } from '../../modules/scanner/lib/classify';
import { isDiscDirectory } from '../../modules/scanner/lib/walk';

export interface Found {
  path: string;
  size: number;
  /** When it was last written to or moved. Unlike the other times of a file, no copying can set it. */
  changed: number;
  format: string;
}

/** The files of one folder, with those of its discs. */
export interface Folder {
  path: string;
  texts: Found[];
  audio: Found[];
  /** Covers and descriptions. */
  beside: Found[];
  /** May be an audiobook in a wrapping that BookOrbit doesn't know. */
  wrapped: Found[];
}

/** Nothing was written for so long: a copy that goes on writes all the time. */
export const QUIET = 60_000;
const DEEPEST = 8;
const MOST_FILES = 500_000;
const WRAPPED = new Set(['mp4', 'aax', 'aaxc', 'aa']);

/** Every folder in the drop folder that has books, once all that came with it is there. Files that lie loose count as one folder. */
export async function settledFolders(root: string, now = Date.now()): Promise<Folder[]> {
  const loose: Found[] = [];
  const settled: Found[] = [];
  for (const entry of await readdir(root, { withFileTypes: true })) {
    const path = join(root, entry.name);
    if (entry.isFile()) loose.push(...(await found(path)));
    if (!entry.isDirectory() || isIgnoredDockEntryName(entry.name)) continue;
    const inside = await walk(path);
    // One by one, as there may be more than can be handed over at once.
    if (isQuiet(inside, now)) for (const file of inside.files) settled.push(file);
  }
  if (isQuiet({ files: loose, changed: 0 }, now)) for (const file of loose) settled.push(file);
  return sorted(settled.filter((file) => !isIgnoredDockEntryName(basename(file.path))));
}

interface Inside {
  files: Found[];
  /** The last change of a folder in it, as something was put into it. */
  changed: number;
}

const isQuiet = ({ files, changed }: Inside, now: number) => files.every((file) => now - file.changed >= QUIET) && now - changed >= QUIET;

/** With the files that are ignored, as one of those may be a copy that isn't finished. */
async function walk(folder: string, depth = 0, all: Inside = { files: [], changed: 0 }): Promise<Inside> {
  if (depth > DEEPEST) return all;
  const info = await stat(folder).catch(() => null);
  if (!info) return all;
  all.changed = Math.max(all.changed, info.ctimeMs);
  // One that can't be read must not keep the others from being filed.
  for (const entry of await readdir(folder, { withFileTypes: true }).catch(() => [])) {
    if (all.files.length >= MOST_FILES) return all;
    const path = join(folder, entry.name);
    if (entry.isFile()) all.files.push(...(await found(path)));
    else if (entry.isDirectory() && !isIgnoredDockEntryName(entry.name)) await walk(path, depth + 1, all);
  }
  return all;
}

async function found(path: string): Promise<Found[]> {
  const info = await stat(path).catch(() => null);
  return info ? [{ path, size: info.size, changed: info.ctimeMs, format: extname(path).toLowerCase().slice(1) }] : [];
}

/** Whether one of them is in the other, or they are the same. */
export function overlap(one: string, other: string): boolean {
  return resolve(one) === resolve(other) || isInsideRoot(one, other) || isInsideRoot(other, one);
}

export function folderOf(file: string): string {
  let folder = dirname(file);
  while (isDiscDirectory(basename(folder))) folder = dirname(folder);
  return folder;
}

function sorted(files: readonly Found[]): Folder[] {
  const folders = new Map<string, Folder>();
  for (const file of files) {
    const path = folderOf(file.path);
    const folder = folders.get(path) ?? { path, texts: [], audio: [], beside: [], wrapped: [] };
    folders.set(path, folder);
    const { role } = classifyFile(file.path);
    if (role === 'content') (isAudioFormat(file.format) ? folder.audio : folder.texts).push(file);
    else if (WRAPPED.has(file.format)) folder.wrapped.push(file);
    else if (role !== 'supplement') folder.beside.push(file);
  }
  return [...folders.values()].filter(({ texts, audio, wrapped }) => texts.length + audio.length + wrapped.length > 0);
}
