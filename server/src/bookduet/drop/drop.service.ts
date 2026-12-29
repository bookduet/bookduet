import { Inject, Injectable, Logger } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { link, mkdir, rmdir, stat, unlink } from 'node:fs/promises';
import { basename, dirname, extname, relative } from 'node:path';
import type { BookDockMetadata } from '@bookorbit/types';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { audioToolsConfig, storageConfig } from '../../config/config';
import type { BookDockFileRow } from '../../db/schema';
import { BookDockFinalizeService } from '../../modules/book-dock/book-dock-finalize.service';
import { BookDockIngestService } from '../../modules/book-dock/book-dock-ingest.service';
import { BookDockRepository } from '../../modules/book-dock/book-dock.repository';
import { classifyFile, isAudioFormat } from '../../modules/scanner/lib/classify';
import { dropConfig } from './drop.config';
import { DropRepository, type NewDrop, type Target } from './drop.repository';
import { folderOf, overlap, settledFolders, type Folder, type Found } from './folders';
import { booksOf, type AudioFile } from './grouping';
import { decide, type Decision, type Dropped } from './matching';
import { recordingOf, type Recording } from './recording';
import { tagsOf, type Tags } from './tags';
import { sameBook } from '../works/names';

/** So that a great many are filed while others are still read. */
const AT_ONCE = 50;
const UNREAD = new Set(['pending', 'extracting', 'fetching']);
const EVENT = 'bookduet.drop';

/** Takes what people put into the drop folder to its place in the library: a recording to its book, when that is there. */
@Injectable()
export class DropService {
  private readonly logger = new Logger(DropService.name);
  private busy = false;
  private started = false;

  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
    @Inject(storageConfig.KEY) private readonly storage: ConfigType<typeof storageConfig>,
    private readonly repository: DropRepository,
    private readonly dock: BookDockRepository,
    private readonly ingest: BookDockIngestService,
    private readonly finalize: BookDockFinalizeService,
  ) {}

  /** The library the books go to: the one chosen, or the only one there can be. */
  async target(): Promise<Target | null> {
    const [all, chosen] = await Promise.all([this.repository.libraries(), this.repository.chosen()]);
    const writable = all.filter((library) => !library.readOnly);
    return writable.find((library) => library.id === chosen) ?? (chosen === null && writable.length === 1 ? writable[0] : null);
  }

  /** A folder that BookOrbit watches too. Two would take the same files then. */
  async clash(): Promise<string | null> {
    return [this.storage.bookDockPath, ...(await this.repository.folders())].find((path) => overlap(this.config.path, path)) ?? null;
  }

  @SystemCron('*/20 * * * * *')
  async sweep(now = Date.now()): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      const target = await this.target();
      if (!target || (await this.clash())) return;
      await mkdir(this.config.path, { recursive: true });
      let taken = 0;
      for (const folder of await settledFolders(this.config.path, now)) if (taken < AT_ONCE) taken += await this.take(folder, target);
      await this.fileAll(target);
      this.started = true;
    } catch (error) {
      this.logger.warn(`[${EVENT}] [fail] ${causeOf(error)} - goes on in a moment`);
    } finally {
      this.busy = false;
    }
  }

  /** Claims the books of a folder, and has BookOrbit read them. How many there were. */
  private async take(folder: Folder, target: Target): Promise<number> {
    const all = [...folder.texts, ...folder.audio, ...folder.wrapped];
    const [claimed, told] = await Promise.all([this.dock.findClaimedPaths(all.map((file) => file.path)), this.repository.told(all.map(markOf))]);
    const isNew = (file: Found) => !claimed.has(file.path) && !told.has(markOf(file));
    for (const file of folder.wrapped.filter(isNew)) await this.unwrap(file);
    const texts = folder.texts.filter(isNew);
    for (const file of texts) await this.claim([file], [], target);
    const audio: (AudioFile & Found)[] = [];
    for (const file of folder.audio.filter(isNew)) {
      const tags = await tagsOf(file.path, this.tools.ffprobePath);
      if (typeof tags === 'string') await this.tellUseless(file, tags);
      else audio.push({ ...file, ...tags });
    }
    const books = booksOf(audio) as (AudioFile & Found)[][];
    for (const book of books) await this.claim(book, books.length === 1 && folder.path !== this.config.path ? folder.beside : [], target);
    return texts.length + books.length;
  }

  private async claim(book: readonly Found[], beside: readonly Found[], target: Target): Promise<void> {
    const [first] = book;
    const free = await this.dock.findClaimedPaths(beside.map((file) => file.path));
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
      [...book, ...beside.filter((file) => !free.has(file.path))].map((file, at) => ({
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
    const path = `${file.path.slice(0, -extname(file.path).length)}.m4b`;
    // Unlike a renaming, this fails when there is such a file.
    const linked = await link(file.path, path).then(
      () => true,
      () => false,
    );
    if (linked) await unlink(file.path);
    else await this.repository.tell({ ...unnamed(file), how: 'failed', why: 'An M4B with this name is beside it' });
  }

  private async tellUseless(file: Found, how: 'locked' | 'broken'): Promise<void> {
    this.logger.warn(`[${EVENT}] [fail] file="${sanitizeLogValue(basename(file.path))}" how=${how} - stays in the drop folder`);
    await this.repository.tell({ ...unnamed(file), how });
  }

  /** Texts first, so that a recording that came with its book finds it. */
  private async fileAll(target: Target): Promise<void> {
    const rows = await this.repository.taken(this.config.path);
    const isAudio = (row: BookDockFileRow) => isAudioFormat(row.format ?? '');
    if (!this.started) for (const row of rows.filter(({ status }) => UNREAD.has(status))) await this.ingest.queuePlacedFile(row.absolutePath);
    const textsWait = rows.some((row) => !isAudio(row) && UNREAD.has(row.status));
    for (const row of [...rows.filter((each) => !isAudio(each)), ...(textsWait ? [] : rows.filter(isAudio))]) {
      if (UNREAD.has(row.status)) continue;
      try {
        await this.file(row, target);
      } catch (error) {
        this.logger.warn(`[${EVENT}] [fail] dockFileId=${row.id} ${causeOf(error)} - stays in the drop folder`);
      }
    }
  }

  private async file(row: BookDockFileRow, target: Target): Promise<void> {
    const info = await stat(row.absolutePath).catch(() => null);
    // Somebody took it out again.
    if (!info) return this.dock.deleteById(row.id);
    const mark = markOf({ path: row.absolutePath, size: info.size, changed: info.ctimeMs });
    const files = (await this.dock.findUnitFiles(row.id)).filter((file) => file.role === 'content');
    const recording = await this.nameOf(row, files.length);
    const { title, author } = recording;
    if (row.status === 'error') return this.leave(row, target, { mark, title, author, how: 'broken', why: row.errorMessage });
    const said = row.embeddedMetadata ?? {};
    const dropped: Dropped = {
      ...recording,
      isbns: [said.isbn13, said.isbn10].filter((isbn) => typeof isbn === 'string'),
      language: said.language,
      formats: [row.format ?? ''],
    };
    const decision = decide(dropped, await this.repository.candidates(target.id, dropped.names, dropped.isbns ?? []));
    const drop: NewDrop = { mark, title, author, how: decision.how, ...('bookId' in decision ? { otherId: decision.bookId } : {}) };
    if (decision.how === 'there') return this.leave(row, target, { ...drop, bookId: decision.bookId, otherId: null });

    const done = await this.place(row, target, decision, recording);
    if (!done.success || !done.bookId) return this.leave(row, target, { ...drop, how: 'failed', otherId: null, why: done.message ?? null });
    const landed = decision.how !== 'own' && done.bookId === decision.bookId;
    // A book without a folder of its own can't take another file: its owner may still put the two together.
    const how = landed ? 'joined' : decision.how === 'joined' ? 'asked' : decision.how;
    await this.repository.tell({ ...drop, how, bookId: done.bookId, otherId: landed ? null : drop.otherId });
    await this.tidy(files.map((file) => dirname(file.absolutePath)));
    this.logger.log(`[${EVENT}] [end] dockFileId=${row.id} bookId=${done.bookId} how=${how} files=${files.length} - dropped book filed`);
  }

  private async place(row: BookDockFileRow, target: Target, decision: Decision, recording: Recording) {
    await this.dock.update(row.id, described(row, recording));
    if (decision.how === 'joined') {
      const book = await this.dock.findJoinTarget(decision.bookId);
      if (book) {
        await this.repository.withoutSidecars(row.id);
        const { bookId, folderPath, storedAsFile, libraryFolderId } = book;
        return this.finalize.finalizeManagedFile(row.id, {
          libraryId: target.id,
          folderId: libraryFolderId,
          joinBook: { bookId, folderPath, storedAsFile },
        });
      }
    }
    return this.finalize.finalizeManagedFile(row.id, { libraryId: target.id, folderId: target.folderId });
  }

  private async nameOf(row: BookDockFileRow, files: number): Promise<Recording> {
    const file = basename(row.absolutePath);
    if (!isAudioFormat(row.format ?? '')) {
      const { title, authors } = row.embeddedMetadata ?? {};
      const named = title
        ? { title, author: authors?.join('; ') ?? '' }
        : recordingOf({ album: null, title: null, author: null, file, folder: null });
      return { shop: null, names: [named], ...named };
    }
    const tags = await tagsOf(row.absolutePath, this.tools.ffprobePath);
    const said: Pick<Tags, 'album' | 'title' | 'author'> = typeof tags === 'string' ? { album: null, title: null, author: null } : tags;
    return recordingOf({ ...said, file, folder: files > 1 ? basename(folderOf(row.absolutePath)) : null });
  }

  /** Hands it to the page of BookOrbit where people sort files themselves. */
  private async leave(row: BookDockFileRow, target: Target, drop: NewDrop): Promise<void> {
    await this.repository.tell(drop);
    await this.dock.update(row.id, {
      autoFinalizeSuppressed: false,
      ...(drop.how === 'there' && {
        holdReason: 'duplicate' as const,
        holdDetail: { libraryId: target.id, libraryName: target.name, bookId: drop.bookId! },
      }),
    });
    this.logger.log(`[${EVENT}] [end] dockFileId=${row.id} how=${drop.how} bookId=${drop.bookId ?? 'none'} - left in the drop folder`);
  }

  /** Takes away the folders that are empty now, and only those. */
  private async tidy(folders: readonly string[]): Promise<void> {
    for (let folder of new Set(folders)) {
      while (relative(this.config.path, folder) && !relative(this.config.path, folder).startsWith('..')) {
        const gone = await rmdir(folder).then(
          () => true,
          () => false,
        );
        if (!gone) break;
        folder = dirname(folder);
      }
    }
  }
}

/**
 * What the file says of itself comes first, unlike in BookOrbit, which lets what it finds online replace even the title.
 * That only adds to it, and only when it surely is the same book. What somebody wrote on the page of BookOrbit stays.
 */
function described(row: BookDockFileRow, { title, author, names, shop }: Recording): Partial<BookDockFileRow> {
  const { fetchedMetadata: found, embeddedMetadata: said, selectedMetadata } = row;
  const authors = found?.authors ?? [];
  const isIt = authors.some(
    (by) => sameBook({ names: [...names, { title, author }] }, { names: [{ title: found?.title ?? '', author: by }] }) === 'sure',
  );
  const named: BookDockMetadata = { ...said, title, ...(author && { authors: author.split(/\s*[;/]\s*/) }) };
  if (shop?.series) Object.assign(named, { seriesName: shop.series, seriesIndex: String(shop.number) });
  return {
    ...(!isIt && { fetchedMetadata: null, fetchedMetadataSources: null, confidence: null }),
    ...(!selectedMetadata && { selectedMetadata: named }),
  };
}

const markOf = ({ path, size, changed }: Pick<Found, 'path' | 'size' | 'changed'>) => `${size} ${Math.round(changed)} ${path}`;
const unnamed = (file: Found) => ({ mark: markOf(file), title: basename(file.path), author: '' });
const causeOf = (error: unknown) =>
  `errorClass=${error instanceof Error ? error.name : 'Error'} error="${sanitizeLogValue(error instanceof Error ? error.message.slice(0, 200) : String(error))}"`;
