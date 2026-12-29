import { Inject, Injectable, Logger } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { constants } from 'node:fs';
import { access, mkdir } from 'node:fs/promises';
import { basename, extname } from 'node:path';
import type { DropProblem } from '@bookorbit/types';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { audioToolsConfig, storageConfig } from '../../config/config';
import { AppSettingsService } from '../../modules/app-settings/app-settings.service';
import { BookDockIngestService } from '../../modules/book-dock/book-dock-ingest.service';
import { BookDockRepository } from '../../modules/book-dock/book-dock.repository';
import { classifyFile } from '../../modules/scanner/lib/classify';
import { UploadDestinationExistsError, UploadStorageService } from '../../modules/upload/upload-storage.service';
import { dropConfig } from './drop.config';
import { DropRepository, type Target } from './drop.repository';
import { causeOf, DropFault, EVENT, reasonOf } from './fault';
import { FilingService } from './filing.service';
import { markOf, whileFailing } from './marks';
import { overlap, settledFolders, type Folder, type Found } from './folders';
import { booksOf, nameOfAll, type AudioFile } from './grouping';
import { moveTo, mustBeMovable } from './moving';
import { Patience } from './patience';
import { tagsOf, type Tags } from './tags';
import { whyUseless } from './texts';

/** So that a great many are filed while others are still read. */
const AT_ONCE = 50;

/** Looks what people put into the drop folder, and hands each book to be filed. */
@Injectable()
export class DropService {
  private readonly logger = new Logger(DropService.name);
  private readonly patience = new Patience<string>();
  /** What files said that couldn't be filed yet, so that they aren't asked again and again. */
  private readonly known = new Map<string, Tags>();
  private busy = false;

  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
    @Inject(storageConfig.KEY) private readonly storage: ConfigType<typeof storageConfig>,
    private readonly repository: DropRepository,
    private readonly dock: BookDockRepository,
    private readonly ingest: BookDockIngestService,
    private readonly filing: FilingService,
    private readonly mover: UploadStorageService,
    private readonly settings: AppSettingsService,
  ) {}

  /** The library the books go to: the one chosen, or the only one there can be. */
  async target(): Promise<Target | DropProblem> {
    const [all, chosen, folders] = await Promise.all([this.repository.libraries(), this.repository.chosen(), this.repository.folders()]);
    const target = theOne(all, chosen);
    if (!target) return 'library';
    if ([this.storage.bookDockPath, ...folders].some((path) => overlap(this.config.path, path))) return 'inside';
    const isWritable = await access(target.path, constants.W_OK).then(
      () => true,
      () => false,
    );
    if (!isWritable) return 'locked';
    if (await this.settings.isBookDockPaused()) return 'paused';
    return (await this.repository.isBeingRead(target.id)) ? 'reading' : target;
  }

  @SystemCron('*/20 * * * * *')
  async sweep(now = Date.now()): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      await this.trying(this.config.path, now, async () => {
        const target = await this.target();
        // Whoever is asked to choose a library may put books into it already.
        if (target !== 'inside') await mkdir(this.config.path, { recursive: true });
        if (typeof target === 'string') return;
        let taken = 0;
        for (const folder of await settledFolders(this.config.path, now)) {
          if (taken < AT_ONCE) await this.trying(`${folder.path}/`, now, async () => void (taken += await this.take(folder, target, now)));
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
  private async take(folder: Folder, target: Target, now: number): Promise<number> {
    const all = [...folder.texts, ...folder.audio, ...folder.wrapped];
    const [claimed, told] = await Promise.all([this.dock.findClaimedPaths(all.map((file) => file.path)), this.repository.told(all.map(markOf))]);
    const isNew = (file: Found) => !claimed.has(file.path) && !told.has(markOf(file));
    for (const file of folder.wrapped.filter(isNew)) await this.opening(file, now, () => this.unwrap(file));
    let taken = 0;
    for (const file of folder.texts.filter(isNew)) {
      const why = await this.opening(file, now, () => mustBeMovable(file.path).then(() => whyUseless(file.path, file.format)));
      if (why) await this.tellUseless(file, why);
      else if (why === null) await this.claim([file], [], target);
      if (why !== undefined) taken++;
    }
    const audio: (AudioFile & Found)[] = [];
    const unread: string[] = [];
    for (const file of folder.audio.filter(isNew)) {
      const tags = this.known.get(markOf(file)) ?? (await this.opening(file, now, () => tagsOf(file.path, this.tools.ffprobePath)));
      if (typeof tags === 'string') await this.tellUseless(file, tags);
      else if (tags) {
        this.known.set(markOf(file), tags);
        audio.push({ ...file, ...tags });
      } else unread.push(file.path);
    }
    const loose = folder.path === this.config.path;
    const books = booksOf(audio, loose) as (AudioFile & Found)[][];
    // Any book it may be a part of waits for a file that can't be opened: without tags nobody knows which.
    const waits = (book: Found[]) => unread.some((path) => !loose || book.some((file) => nameOfAll(file.path) === nameOfAll(path)));
    for (const book of books.filter((files) => !waits(files))) {
      await this.claim(book, books.length === 1 && !loose ? folder.beside : [], target);
      for (const file of book) this.known.delete(markOf(file));
      taken++;
    }
    return taken;
  }

  /** What a file is found to be, or nothing when it can't be opened for now. The others don't wait for it. */
  private async opening<T>(file: Found, now: number, look: () => Promise<T>): Promise<T | undefined> {
    const mark = markOf(file);
    if (!this.patience.mayTry(mark, now)) return undefined;
    try {
      const seen = await look();
      this.patience.done(mark);
      await this.repository.untell(whileFailing(file.path));
      return seen;
    } catch (error) {
      this.patience.failed(mark, now);
      const why = reasonOf(error);
      if (why) await this.repository.tell({ ...unnamed(file), mark: whileFailing(file.path), how: 'failed', why });
      this.logger.warn(`[${EVENT}] [fail] file="${sanitizeLogValue(basename(file.path))}" ${causeOf(error)} - tried again later`);
      return undefined;
    }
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
      await moveTo(this.mover, file.path, `${file.path.slice(0, -extname(file.path).length)}.m4b`);
    } catch (error) {
      if (error instanceof UploadDestinationExistsError) throw new DropFault('beside', 'An M4B with this name is beside it');
      throw error;
    }
  }

  private async tellUseless(file: Found, how: 'locked' | 'broken'): Promise<void> {
    this.logger.warn(`[${EVENT}] [fail] file="${sanitizeLogValue(basename(file.path))}" how=${how} - stays in the drop folder`);
    await this.repository.tell({ ...unnamed(file), how });
  }
}

/** The library that is chosen, or the only one there can be. */
export function theOne(libraries: readonly Target[], chosen: number | null): Target | null {
  const writable = libraries.filter((library) => !library.readOnly);
  return writable.find(({ id }) => id === chosen) ?? (chosen === null && writable.length === 1 ? writable[0] : null);
}

const unnamed = (file: Found) => ({ mark: markOf(file), title: basename(file.path), author: '' });
