import { randomUUID } from 'node:crypto';
import { mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';

import { Inject, Injectable } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import { storageConfig } from '../../config/config';

/** Every sentence that was ever made, in a file of its own, so that no sentence is made twice. */
@Injectable()
export class Said {
  private readonly folder: string;

  constructor(@Inject(storageConfig.KEY) storage: ConfigType<typeof storageConfig>) {
    this.folder = join(storage.appDataPath, 'bookduet', 'voices');
  }

  async find(name: string): Promise<Buffer | null> {
    try {
      return await readFile(this.pathOf(name));
    } catch (problem) {
      if ((problem as NodeJS.ErrnoException).code === 'ENOENT') return null;
      throw problem;
    }
  }

  /** Whoever reads it meanwhile sees all of it or nothing. */
  async keep(name: string, sound: Buffer): Promise<void> {
    const path = this.pathOf(name);
    const part = `${path}.${randomUUID()}.part`;
    await mkdir(dirname(path), { recursive: true });
    await writeFile(part, sound);
    await rename(part, path);
  }

  async forget(name: string): Promise<void> {
    await rm(this.pathOf(name), { force: true });
  }

  private pathOf(name: string): string {
    return join(this.folder, name.slice(0, 2), `${name}.ogg`);
  }
}
