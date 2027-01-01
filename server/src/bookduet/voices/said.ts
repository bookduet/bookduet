import { randomUUID } from 'node:crypto';
import { access, mkdir, open, readdir, rename, rm, stat, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';

import { Inject, Injectable } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import { storageConfig } from '../../config/config';

const DAY = 24 * 60 * 60 * 1000;

const isMissing = (problem: unknown) => (problem as NodeJS.ErrnoException).code === 'ENOENT';

/** Every sentence that was made, in a file of its own, so that none is made twice. The date of a file is the day it was last heard. */
@Injectable()
export class Said {
  private readonly folder: string;

  /** Null until somebody asks, for it takes a look at every file. */
  private used: number | null = null;

  constructor(@Inject(storageConfig.KEY) storage: ConfigType<typeof storageConfig>) {
    this.folder = join(storage.appDataPath, 'bookduet', 'voices');
  }

  /** Unless it [isHeard] its date stays. */
  async find(name: string, isHeard = true): Promise<Buffer | null> {
    try {
      await using file = await open(this.pathOf(name));
      const now = Date.now();
      if (isHeard && (await file.stat()).mtimeMs < now - DAY) await file.utimes(now / 1000, now / 1000);
      return await file.readFile();
    } catch (problem) {
      if (isMissing(problem)) return null;
      throw problem;
    }
  }

  async has(name: string): Promise<boolean> {
    return access(this.pathOf(name)).then(
      () => true,
      () => false,
    );
  }

  /** Whoever reads it meanwhile sees all of it or nothing. */
  async keep(name: string, sound: Buffer): Promise<void> {
    const path = this.pathOf(name);
    const part = `${path}.${randomUUID()}.part`;
    await mkdir(dirname(path), { recursive: true });
    await writeFile(part, sound);
    await rename(part, path);
    if (this.used !== null) this.used += sound.length;
  }

  async forget(name: string): Promise<void> {
    await rm(this.pathOf(name), { force: true });
    this.used = null;
  }

  async usedBytes(): Promise<number> {
    if (this.used !== null) return this.used;
    let all = 0;
    for await (const { size } of this.files()) all += size;
    this.used = all;
    return all;
  }

  /** Throws away what nobody heard for longest until no more than [bytes] are left. */
  async makeRoom(bytes: number): Promise<void> {
    // There may be millions of files: it remembers the days, not the files.
    const days = new Map<number, number>();
    let all = 0;
    for await (const { day, size } of this.files()) {
      days.set(day, (days.get(day) ?? 0) + size);
      all += size;
    }
    this.used = all;
    if (all <= bytes) return;

    // All of the oldest days goes, and of the [last] one as much as is still too much.
    let tooMuch = all - bytes;
    let last = 0;
    for (const [day, size] of [...days].sort(([one], [other]) => one - other)) {
      last = day;
      if (tooMuch <= size) break;
      tooMuch -= size;
    }
    for await (const { path, day, size } of this.files()) {
      if (day > last || (day === last && tooMuch <= 0)) continue;
      await rm(path, { force: true });
      if (day === last) tooMuch -= size;
    }
    this.used = null;
  }

  private async *files(): AsyncGenerator<{ path: string; size: number; day: number }> {
    for (const part of await this.namesIn(this.folder)) {
      const folder = join(this.folder, part);
      for (const name of await this.namesIn(folder)) {
        const path = join(folder, name);
        const file = await stat(path).catch(() => null);
        if (file) yield { path, size: file.size, day: Math.floor(file.mtimeMs / DAY) };
      }
    }
  }

  private async namesIn(folder: string): Promise<string[]> {
    try {
      return await readdir(folder);
    } catch (problem) {
      if (isMissing(problem)) return [];
      throw problem;
    }
  }

  private pathOf(name: string): string {
    return join(this.folder, name.slice(0, 2), `${name}.ogg`);
  }
}
