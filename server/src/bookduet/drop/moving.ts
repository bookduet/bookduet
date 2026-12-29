import { createHash } from 'node:crypto';
import { constants, createReadStream } from 'node:fs';
import { access, stat, unlink } from 'node:fs/promises';
import { pipeline } from 'node:stream/promises';

import type { UploadStorageService } from '../../modules/upload/upload-storage.service';
import { DropFault } from './fault';

/** Moves a file, but never over another one, and to another disk only as a whole. */
export async function moveTo(storage: UploadStorageService, from: string, to: string): Promise<void> {
  await storage.linkToPath(from, to);
  await unlink(from);
}

export async function mustBeReadable(path: string): Promise<void> {
  await access(path, constants.R_OK).catch((error: NodeJS.ErrnoException) => {
    if (error.code === 'EACCES' || error.code === 'EPERM') throw new DropFault('unreadable', 'The server may not read this file');
    throw error;
  });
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

export async function areEqual(one: string, other: string): Promise<boolean> {
  const [a, b] = await Promise.all([one, other].map(digest));
  return a === b;
}

async function digest(path: string): Promise<string> {
  const hash = createHash('sha256');
  await pipeline(createReadStream(path), hash);
  return hash.digest('hex');
}
