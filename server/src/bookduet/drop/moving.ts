import { constants } from 'node:fs';
import { access, stat, unlink } from 'node:fs/promises';
import { dirname } from 'node:path';

import type { UploadStorageService } from '../../modules/upload/upload-storage.service';
import { DropFault } from './fault';

/** Moves a file, but never over another one, and to another disk only as a whole. */
export async function moveTo(storage: UploadStorageService, from: string, to: string): Promise<void> {
  await storage.linkToPath(from, to);
  await unlink(from);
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
