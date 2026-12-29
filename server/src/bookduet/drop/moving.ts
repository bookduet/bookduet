import { constants } from 'node:fs';
import { access, readdir, stat, unlink } from 'node:fs/promises';
import { dirname, join } from 'node:path';

import type { UploadStorageService } from '../../modules/upload/upload-storage.service';
import { DropFault } from './fault';

/** Moves a file, but never over another one, and to another disk only as a whole. */
export async function moveTo(storage: UploadStorageService, from: string, to: string): Promise<void> {
  await storage.linkToPath(from, to);
  await unlink(from);
}

const HALF = /^\.bookorbit-upload-[\da-f-]{36}\.tmp$/;

/** Takes away what a stop of the server left of copies to another disk. What was written since it started may still grow. */
export async function withoutHalves(folders: Iterable<string>): Promise<void> {
  const started = Date.now() - process.uptime() * 1000;
  for (const folder of folders) {
    for (const name of (await readdir(folder).catch(() => [])).filter((each) => HALF.test(each))) {
      const path = join(folder, name);
      if ((await stat(path)).mtimeMs < started) await unlink(path);
    }
  }
}

/** What may be read but not moved would be copied to the library, and be found in the folder again. */
export async function mustBeMovable(path: string): Promise<void> {
  try {
    await access(path, constants.R_OK);
    await access(dirname(path), constants.W_OK);
  } catch (error) {
    if (!['EACCES', 'EPERM', 'EROFS'].includes((error as NodeJS.ErrnoException).code ?? '')) throw error;
    throw new DropFault('unreadable', 'The server may not read or move this file');
  }
}

export async function isThere(path: string, size: number | null): Promise<boolean> {
  try {
    const info = await stat(path);
    return info.isFile() && (size === null || info.size === size);
  } catch (error) {
    if (['ENOENT', 'ENOTDIR'].includes((error as NodeJS.ErrnoException).code ?? '')) return false;
    throw error;
  }
}
