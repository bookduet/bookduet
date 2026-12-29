import { Inject, Injectable, Logger } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { rmdir, stat, unlink } from 'node:fs/promises';
import { basename, dirname, join, relative } from 'node:path';
import type { BookDockMetadata } from '@bookorbit/types';

import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { audioToolsConfig } from '../../config/config';
import type { BookDockFileRow } from '../../db/schema';
import { BookDockFinalizeService, mergeBookDockMetadata } from '../../modules/book-dock/book-dock-finalize.service';
import { BookDockIngestService } from '../../modules/book-dock/book-dock-ingest.service';
import { BookDockRepository } from '../../modules/book-dock/book-dock.repository';
import { MetadataService } from '../../modules/metadata/metadata.service';
import { isAudioFormat } from '../../modules/scanner/lib/classify';
import { UploadStorageService } from '../../modules/upload/upload-storage.service';
import { UploadValidatorService } from '../../modules/upload/upload-validator.service';
import { sameBook } from '../works/names';
import { dropConfig } from './drop.config';
import { DropRepository, type Move, type NewDrop, type Target } from './drop.repository';
import { DropFault, reasonOf } from './fault';
import { folderOf, type Found } from './folders';
import { decide, type Decision } from './matching';
import { areEqual, isThere, moveTo } from './moving';
import { Patience } from './patience';
import { recordingOf, type Recording } from './recording';
import { tagsOf, type Tags } from './tags';

export const EVENT = 'bookduet.drop';
const UNREAD = new Set(['pending', 'extracting', 'fetching']);
/** BookOrbit says that it has read a file a moment before it asks the sites about it. */
const A_MOMENT = 3_000;
/** When nothing was read for so long, nothing will be. */
const STUCK = 10 * 60_000;
/** Books of the same name by nobody known. */
const MOST_ALIKE = 20;

type Files = { from: string; size: number | null }[];
type Join = { bookId: number; folderPath: string; storedAsFile: boolean };

/** Brings what was taken from the drop folder to its place in the library: a recording to its book, when that is there. */
@Injectable()
export class FilingService {
  private readonly logger = new Logger(FilingService.name);
  private readonly patience = new Patience<number>();
  private started = false;

  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
    private readonly repository: DropRepository,
    private readonly dock: BookDockRepository,
    private readonly ingest: BookDockIngestService,
    private readonly finalize: BookDockFinalizeService,
    private readonly validator: UploadValidatorService,
    private readonly mover: UploadStorageService,
    private readonly metadata: MetadataService,
  ) {}

  /** Texts first, so that a recording that came with its book finds it. */
  async fileAll(target: Target, now: number): Promise<void> {
    const all = (await this.repository.taken(this.config.path)).filter((row) => this.patience.mayTry(row.id, now));
    const rows: BookDockFileRow[] = [];
    for (const row of all) await this.trying(row, now, async () => void ((await this.isWhole(row)) && !row.holdReason && rows.push(row)));

    const unread = rows.filter((row) => UNREAD.has(row.status));
    const isStuck = unread.length > 0 && rows.every((row) => now - row.updatedAt.getTime() > STUCK);
    if (!this.started || isStuck) for (const row of unread) await this.ingest.queuePlacedFile(row.absolutePath);
    this.started = true;

    const [texts, audio] = [rows.filter((row) => !isAudio(row)), rows.filter(isAudio)];
    const textsWait = !isStuck && texts.some((row) => UNREAD.has(row.status));
    for (const row of [...texts, ...(textsWait ? [] : audio)]) {
      const isRead = !UNREAD.has(row.status) && now - row.updatedAt.getTime() >= A_MOMENT;
      if (isRead) await this.trying(row, now, () => this.file(row.id, target));
    }
  }

  private async trying(row: BookDockFileRow, now: number, act: () => Promise<void>): Promise<void> {
    try {
      await act();
    } catch (error) {
      this.patience.failed(row.id, now);
      this.logger.warn(`[${EVENT}] [fail] dockFileId=${row.id} ${causeOf(error)} - tried again later`);
    }
  }

  /** Whether all its files are where they were. If somebody took one out, what is left is looked at anew. */
  private async isWhole(row: BookDockFileRow): Promise<boolean> {
    const move = await this.repository.moveOf(row.id);
    if (move && (await this.isResumed(row, move))) return false;
    for (const { from, size } of await this.filesOf(row)) {
      if (await isThere(from, size)) continue;
      await this.dock.deleteById(row.id);
      await this.repository.untell(whileTrying(row));
      return false;
    }
    const beside = (await this.dock.findUnitFiles(row.id)).filter((file) => file.role !== 'content').map((file) => file.absolutePath);
    const gone: string[] = [];
    for (const path of beside) if (!(await isThere(path, null))) gone.push(path);
    if (gone.length > 0) await this.repository.withoutFiles(row.id, gone);
    return true;
  }

  /**
   * After a stop in the middle of a move: either all was done but to say so, or what was moved comes back, to go again together.
   * The move is kept then, as the library may know half of the recording by now, and would be asked in vain where it belongs.
   */
  private async isResumed(row: BookDockFileRow, move: Move): Promise<boolean> {
    const owners = await this.repository.ownersOf(move.files.map((file) => file.to));
    const left = await Promise.all(move.files.map((file) => isThere(file.from, file.size)));
    const [bookId, ...others] = new Set(move.files.map((file) => owners.get(file.to)));
    if (bookId !== undefined && others.length === 0 && !left.includes(true)) {
      // Its details are written last, so they may be missing.
      if (!(await this.repository.hasTitle(bookId))) await this.metadata.extractAndSave(bookId, move.files[0].to, row.format ?? '');
      await this.finish(row, { ...move.drop, bookId }, move.files);
      return true;
    }
    let isBack = false;
    for (const [at, { from, to, size }] of move.files.entries()) {
      if (!(await isThere(to, size))) continue;
      if (!left[at]) {
        await moveTo(this.mover, to, from);
        isBack = true;
      } else if (await areEqual(from, to)) {
        // Nothing was there before the move, so this is its copy.
        await unlink(to);
        isBack ||= owners.has(to);
      }
    }
    if (!isBack && !move.isBack) await this.repository.moved(row.id);
    else if (isBack) await this.repository.moving({ ...move, isBack });
    return false;
  }

  private async file(id: number, target: Target): Promise<void> {
    // Somebody may have written something on the page of BookOrbit since.
    const row = await this.dock.findById(id);
    if (!row || row.holdReason) return;
    const info = await stat(row.absolutePath);
    const mark = markOf({ path: row.absolutePath, size: info.size, changed: info.ctimeMs });
    if (row.status === 'error' && (await this.repository.told([mark])).has(mark)) return;
    const files = await this.filesOf(row);
    const recording = await this.nameOf(row, files.length);
    const { title, author } = recording;
    const named = { mark, title, author };
    if (row.status === 'error') return this.tell(row, { ...named, how: 'broken' });
    const move = await this.repository.moveOf(id);
    const decision = move ? decided(move.drop) : await this.decide(row, target, recording);
    if (decision.how === 'there') {
      const { bookId } = decision;
      await this.tell(row, { ...named, how: 'there', bookId });
      await this.dock.update(id, { holdReason: 'duplicate', holdDetail: { libraryId: target.id, libraryName: target.name, bookId } });
      return;
    }

    await this.dock.update(id, described(row, recording));
    const book = decision.how === 'joined' ? await this.dock.findJoinTarget(decision.bookId) : undefined;
    // A book without a folder of its own can't take another file: its owner may still put the two together.
    const join = book?.status === 'present' && !book.storedAsFile ? book : null;
    const how = decision.how === 'joined' && !join ? 'asked' : decision.how;
    const drop: NewDrop = { ...named, how, bookId: join?.bookId, otherId: how === 'asked' && 'bookId' in decision ? decision.bookId : null };
    try {
      const moves = join ? await this.pathsInBook(row, target, files, join) : await this.pathsOfItsOwn(row, target, files, move);
      await this.repository.moving({ dockFileId: id, files: moves, drop, isBack: false });
      if (join) await this.repository.withoutSidecars(id);
      const folderId = join?.libraryFolderId ?? target.folderId;
      const done = await this.finalize.finalizeManagedFile(id, { libraryId: target.id, folderId, ...(join && { joinBook: join }) });
      if (!done.success || !done.bookId) throw new Error(done.message ?? 'BookOrbit could not file it');
      await this.finish(row, { ...drop, bookId: done.bookId }, moves);
    } catch (error) {
      await this.repository.tell({ ...drop, mark: whileTrying(row), how: 'failed', bookId: null, otherId: null, why: reasonOf(error) });
      throw error;
    }
  }

  private async decide(row: BookDockFileRow, target: Target, recording: Recording): Promise<Decision> {
    const { isbn13, isbn10, language } = row.embeddedMetadata ?? {};
    const isbns = [isbn13, isbn10].filter((isbn) => typeof isbn === 'string');
    const candidates = await this.repository.candidates(target.id, [...recording.names, ...recording.hints], isbns);
    const found = decide({ ...recording, isbns, language, formats: [row.format ?? ''] }, candidates);
    return found.how === 'there' && row.holdDetail?.keepBoth ? { how: 'own' } : found;
  }

  private async finish(row: BookDockFileRow, drop: NewDrop, files: Files): Promise<void> {
    await this.tell(row, drop);
    await this.repository.moved(row.id);
    await this.dock.deleteById(row.id);
    await this.tidy(files.map((file) => dirname(file.from)));
  }

  private async tell(row: BookDockFileRow, drop: NewDrop): Promise<void> {
    await this.repository.untell(whileTrying(row));
    this.patience.done(row.id);
    await this.repository.tell({ otherId: null, why: null, ...drop });
    this.logger.log(`[${EVENT}] [end] dockFileId=${row.id} bookId=${drop.bookId ?? 'none'} how=${drop.how} - dropped book looked at`);
  }

  private async pathsInBook(row: BookDockFileRow, target: Target, files: Files, { folderPath }: Join): Promise<Move['files']> {
    const paths = this.pathsIn(folderPath, files, basename(await this.destinationOf(row, target)));
    for (const { to } of paths) if (await isThere(to, null)) throw new DropFault('taken', `The book already has a file ${basename(to)}`);
    return paths;
  }

  /** BookOrbit adds a file to whatever book has the folder that its name leads to. Another book of that name gets a number. */
  private async pathsOfItsOwn(row: BookDockFileRow, target: Target, files: Files, before: Move | null): Promise<Move['files']> {
    // A scan between a stop and now made a book of what had arrived, and the rest belongs to it.
    const isHalfOfIt = async (bookId: number) =>
      (await this.repository.filesOf(bookId)).every((path) => before?.files.some((file) => file.to === path));
    const { selectedMetadata } = (await this.dock.findById(row.id)) ?? row;
    for (let copy = 1; copy <= MOST_ALIKE; copy++) {
      if (copy > 1) await this.dock.update(row.id, { selectedMetadata: { ...selectedMetadata, title: `${selectedMetadata?.title} (${copy})` } });
      const to = await this.destinationOf(row, target);
      const within = this.withinBook(files)[0];
      const folder = join(target.path, files.length > 1 && to.endsWith(`/${within}`) ? to.slice(0, -within.length - 1) : dirname(to));
      const paths = this.pathsIn(folder, files, basename(to));
      const isFree = (await Promise.all(paths.map((path) => isThere(path.to, null)))).every((is) => !is);
      const there = isFree ? await this.repository.bookIn(target.id, folder) : null;
      if (isFree && (there === null || (await isHalfOfIt(there)))) return paths;
    }
    throw new Error('Too many books have this name');
  }

  /** Where BookOrbit's naming would put it, from the folder of the library on. */
  private async destinationOf(row: BookDockFileRow, target: Target): Promise<string> {
    const { items } = await this.finalize.previewFinalize(0, true, true, [row.id], undefined, undefined, target.id, target.folderId);
    const [item] = items;
    if (!item?.newName) throw new Error(item?.message ?? 'BookOrbit has no place for it');
    return item.newName;
  }

  /** Several files keep their names and the folders of their discs. A single one takes that of the book. */
  private pathsIn(folder: string, files: Files, name: string): Move['files'] {
    const within = this.withinBook(files);
    return files.map(({ from, size }, at) => ({ from, size, to: join(folder, files.length > 1 ? within[at] : name) }));
  }

  private withinBook(files: Files): string[] {
    let root = dirname(files[0].from);
    while (!files.every((file) => file.from.startsWith(`${root}/`))) root = dirname(root);
    return files.map(({ from }) =>
      relative(root, from)
        .split('/')
        .map((part) => this.validator.sanitizeFilename(part))
        .join('/'),
    );
  }

  private async filesOf(row: BookDockFileRow): Promise<Files> {
    const files = (await this.dock.findUnitFiles(row.id)).filter((file) => file.role === 'content');
    if (files.length === 0) return [{ from: row.absolutePath, size: row.fileSize }];
    // As BookOrbit moves them.
    return [...files]
      .sort((a, b) => Number(b.absolutePath === row.absolutePath) - Number(a.absolutePath === row.absolutePath))
      .map((file) => ({ from: file.absolutePath, size: file.fileSize }));
  }

  private async nameOf(row: BookDockFileRow, files: number): Promise<Recording> {
    const file = basename(row.absolutePath);
    if (!isAudio(row)) {
      const { title, authors } = row.embeddedMetadata ?? {};
      const named = title ? { title, author: authors?.join('; ') ?? '' } : null;
      return named
        ? { shop: null, names: [named], hints: [], ...named }
        : recordingOf({ album: null, title: null, author: null, file, folder: null, alone: true });
    }
    const tags = await tagsOf(row.absolutePath, this.tools.ffprobePath);
    const said: Pick<Tags, 'album' | 'title' | 'author'> = typeof tags === 'string' ? { album: null, title: null, author: null } : tags;
    const folder = folderOf(row.absolutePath);
    return recordingOf({ ...said, file, folder: files > 1 && folder !== this.config.path ? basename(folder) : null, alone: files === 1 });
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
 * All of it is written down here, as BookOrbit names the folder from more than it says beforehand.
 */
function described(row: BookDockFileRow, { title, author, names, shop }: Recording): Partial<BookDockFileRow> {
  const { fetchedMetadata: found, embeddedMetadata: said, selectedMetadata } = row;
  const authors = found?.authors ?? [];
  const isIt = authors.some(
    (by) => sameBook({ names: [...names, { title, author }] }, { names: [{ title: found?.title ?? '', author: by }] }) === 'sure',
  );
  const named: BookDockMetadata = { title, ...(author && { authors: author.split(/\s*[;/]\s*/) }) };
  if (shop?.series) Object.assign(named, { seriesName: shop.series, seriesIndex: String(shop.number) });
  // A cover that was found stays apart: BookOrbit takes one that is written here for somebody's choice.
  const extra = isIt ? { ...found, coverUrl: undefined } : null;
  return {
    ...(!isIt && { fetchedMetadata: null, fetchedMetadataSources: null, confidence: null }),
    selectedMetadata: mergeBookDockMetadata(extra, said, selectedMetadata ?? named),
  };
}

function decided({ how, bookId, otherId }: NewDrop): Decision {
  if (how === 'joined' && bookId) return { how, bookId };
  return how === 'asked' && otherId ? { how, bookId: otherId } : { how: 'own' };
}

/** Its files change as they are moved there and back, so this is what a book is known by until it is filed. */
const whileTrying = (row: BookDockFileRow) => `taken ${row.id}`;
const isAudio = (row: BookDockFileRow) => isAudioFormat(row.format ?? '');
export const markOf = ({ path, size, changed }: Pick<Found, 'path' | 'size' | 'changed'>) => `${size} ${Math.round(changed)} ${path}`;
/** What a file is known by that can't be opened for now, whatever is done about it. */
export const whileClosed = (path: string) => `failed ${path}`;
/** The file it is of, unless it was taken already. */
export const pathOf = (mark: string) => /^(?:\d+ \d+|failed) (.+)$/s.exec(mark)?.[1] ?? null;
export const causeOf = (error: unknown) =>
  `errorClass=${error instanceof Error ? error.name : 'Error'} error="${sanitizeLogValue(error instanceof Error ? error.message.slice(0, 200) : String(error))}"`;
