import { Inject, Injectable, Logger } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { constants } from 'node:fs';
import { access, mkdir } from 'node:fs/promises';
import { basename, extname } from 'node:path';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { audioToolsConfig, storageConfig } from '../../config/config';
import { BookDockIngestService } from '../../modules/book-dock/book-dock-ingest.service';
import { BookDockRepository } from '../../modules/book-dock/book-dock.repository';
import { classifyFile } from '../../modules/scanner/lib/classify';
import { dropConfig } from './drop.config';
import { DropRepository, type Target } from './drop.repository';
import { causeOf, EVENT, FilingService, markOf } from './filing.service';
import { overlap, settledFolders, type Folder, type Found } from './folders';
import { booksOf, type AudioFile } from './grouping';
import { moveTo } from './moving';
import { Patience } from './patience';
import { tagsOf } from './tags';
import { whyUseless } from './texts';

/** So that a great many are filed while others are still read. */
const AT_ONCE = 50;

/** Why nothing is taken: no library is chosen, it can't be written to, or BookOrbit watches the drop folder too. */
export type Problem = 'library' | 'locked' | 'inside';

/** Looks what people put into the drop folder, and hands each book to be filed. */
@Injectable()
export class DropService {
  private readonly logger = new Logger(DropService.name);
  private readonly patience = new Patience<string>();
  private busy = false;

  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
    @Inject(storageConfig.KEY) private readonly storage: ConfigType<typeof storageConfig>,
    private readonly repository: DropRepository,
    private readonly dock: BookDockRepository,
    private readonly ingest: BookDockIngestService,
    private readonly filing: FilingService,
  ) {}

  /** The library the books go to: the one chosen, or the only one there can be. */
  async target(): Promise<Target | Problem> {
    const [all, chosen, folders] = await Promise.all([this.repository.libraries(), this.repository.chosen(), this.repository.folders()]);
    const writable = all.filter((library) => !library.readOnly);
    const target = writable.find((library) => library.id === chosen) ?? (chosen === null && writable.length === 1 ? writable[0] : null);
    if (!target) return 'library';
    if ([this.storage.bookDockPath, ...folders].some((path) => overlap(this.config.path, path))) return 'inside';
    return access(target.path, constants.W_OK).then(
      () => target,
      () => 'locked' as const,
    );
  }

  @SystemCron('*/20 * * * * *')
  async sweep(now = Date.now()): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      await this.trying(this.config.path, now, async () => {
        const target = await this.target();
        if (typeof target === 'string') return;
        await mkdir(this.config.path, { recursive: true });
        let taken = 0;
        for (const folder of await settledFolders(this.config.path, now)) {
          if (taken < AT_ONCE) await this.trying(`${folder.path}/`, now, async () => void (taken += await this.take(folder, target)));
        }
        await this.filing.fileAll(target, now);
      });
    } finally {
      this.busy = false;
    }
  }

  private async trying(what: string, now: number, act: () => Promise<void>): Promise<void> {
    if (!this.patience.mayTry(what, now)) return;
    try {
      await act();
      this.patience.done(what);
    } catch (error) {
      this.patience.failed(what, now);
      this.logger.warn(`[${EVENT}] [fail] folder="${sanitizeLogValue(basename(what))}" ${causeOf(error)} - tried again later`);
    }
  }

  /** Claims the books of a folder, and has BookOrbit read them. How many there were. */
  private async take(folder: Folder, target: Target): Promise<number> {
    const all = [...folder.texts, ...folder.audio, ...folder.wrapped];
    const [claimed, told] = await Promise.all([this.dock.findClaimedPaths(all.map((file) => file.path)), this.repository.told(all.map(markOf))]);
    const isNew = (file: Found) => !claimed.has(file.path) && !told.has(markOf(file));
    for (const file of folder.wrapped.filter(isNew)) await this.unwrap(file);
    let taken = 0;
    for (const file of folder.texts.filter(isNew)) {
      const why = await whyUseless(file.path, file.format);
      if (why) await this.tellUseless(file, why);
      else await this.claim([file], [], target);
      taken++;
    }
    const audio: (AudioFile & Found)[] = [];
    for (const file of folder.audio.filter(isNew)) {
      const tags = await tagsOf(file.path, this.tools.ffprobePath);
      if (typeof tags === 'string') await this.tellUseless(file, tags);
      else audio.push({ ...file, ...tags });
    }
    const loose = folder.path === this.config.path;
    const books = booksOf(audio, loose) as (AudioFile & Found)[][];
    for (const book of books) await this.claim(book, books.length === 1 && !loose ? folder.beside : [], target);
    return taken + books.length;
  }

  private async claim(book: readonly Found[], beside: readonly Found[], target: Target): Promise<void> {
    const [first] = book;
    const taken = await this.dock.findClaimedPaths(beside.map((file) => file.path));
    await this.dock.createUnit(
      {
        fileName: basename(first.path),
        absolutePath: first.path,
        fileSize: first.size,
        format: first.format,
        status: 'pending',
        targetLibraryId: target.id,
        targetFolderId: target.folderId,
        // BookOrbit leaves it alone then, whatever its own settings say.
        autoFinalizeSuppressed: true,
      },
      [...book, ...beside.filter((file) => !taken.has(file.path))].map((file, at) => ({
        absolutePath: file.path,
        fileName: basename(file.path),
        fileSize: file.size,
        format: file.format,
        role: classifyFile(file.path).role,
        sortOrder: at < book.length ? at : null,
      })),
    );
    await this.ingest.queuePlacedFile(first.path);
  }

  /** An MP4 with nothing but sound is an M4B by another name. */
  private async unwrap(file: Found): Promise<void> {
    const tags = await tagsOf(file.path, this.tools.ffprobePath);
    if (typeof tags === 'string') return this.tellUseless(file, tags);
    try {
      await moveTo(file.path, `${file.path.slice(0, -extname(file.path).length)}.m4b`);
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code !== 'EEXIST') throw error;
      await this.repository.tell({ ...unnamed(file), how: 'failed', why: 'An M4B with this name is beside it' });
    }
  }

  private async tellUseless(file: Found, how: 'locked' | 'broken'): Promise<void> {
    this.logger.warn(`[${EVENT}] [fail] file="${sanitizeLogValue(basename(file.path))}" how=${how} - stays in the drop folder`);
    await this.repository.tell({ ...unnamed(file), how });
  }
}

const unnamed = (file: Found) => ({ mark: markOf(file), title: basename(file.path), author: '' });
