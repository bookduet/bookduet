import { mkdir, mkdtemp, readdir, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join, relative } from 'node:path';

import type { BookDockFileRow, BookDockUnitFileRow } from '../../db/schema';
import { UploadStorageService } from '../../modules/upload/upload-storage.service';
import { UploadValidatorService } from '../../modules/upload/upload-validator.service';
import type { Move, NewDrop, Target } from './drop.repository';
import { FilingService } from './filing.service';
import { markOf } from './marks';
import type { InLibrary } from './matching';

const MINUTE = 60_000;
const NOW = Date.now();
const sound = (tags: Record<string, string>) =>
  JSON.stringify({ format: { format_name: 'mp4', duration: '600', tags }, streams: [{ codec_type: 'audio' }] });

describe('Bringing what was dropped to its place', () => {
  let root: string;
  let service: FilingService;
  let target: Target;
  let rows: Map<number, BookDockFileRow>;
  let units: Map<number, BookDockUnitFileRow[]>;
  let moves: Map<number, Move>;
  let told: Map<string, NewDrop>;
  let library: InLibrary[];
  /** The book of each file that the library knows. */
  let owners: Map<string, number>;
  const at = (path: string) => join(root, path);

  const repository = {
    taken: () => Promise.resolve([...rows.values()]),
    moves: () => Promise.resolve(new Map(moves)),
    moveOf: (id: number) => Promise.resolve(moves.get(id) ?? null),
    moving: (move: Move) => Promise.resolve(void moves.set(move.dockFileId, move)),
    moved: (id: number) => Promise.resolve(void moves.delete(id)),
    told: (marks: string[]) => Promise.resolve(new Set(marks.filter((mark) => told.has(mark)))),
    tell: (drop: NewDrop) => Promise.resolve(void told.set(drop.mark, drop)),
    untell: (mark: string) => Promise.resolve(void told.delete(mark)),
    candidates: () => Promise.resolve(library),
    ownersOf: (paths: string[]) => Promise.resolve(new Map([...owners].filter(([path]) => paths.includes(path)))),
    filesOf: (book: number) => Promise.resolve([...owners].filter(([, id]) => id === book).map(([path]) => path)),
    bookIn: (_: number, folder: string) => Promise.resolve([...owners].find(([path]) => dirname(path) === folder)?.[1] ?? null),
    withoutSidecars: vi.fn(),
    withoutFiles: vi.fn(),
    hasTitle: vi.fn(),
    call: vi.fn(),
  };
  const dock = {
    findUnitFilesByDockFileIds: () => Promise.resolve(units),
    findUnitFiles: (id: number) => Promise.resolve(units.get(id) ?? []),
    findById: (id: number) => Promise.resolve(rows.get(id)),
    update: (id: number, more: Partial<BookDockFileRow>) => Promise.resolve(void rows.set(id, { ...rows.get(id)!, ...more })),
    deleteById: (id: number) => Promise.resolve(void rows.delete(id)),
    findJoinTarget: vi.fn(),
  };
  const ingest = { queuePlacedFile: vi.fn() };
  const finalize = { previewFinalize: vi.fn(), finalizeManagedFile: vi.fn() };
  const metadata = { extractAndSave: vi.fn(), replaceAuthors: vi.fn() };
  const mover = new UploadStorageService({} as never);

  /** Files that were taken from the drop folder and read, the first of which names the row. */
  const take = async (id: number, files: Record<string, string>, more: Partial<BookDockFileRow> = {}) => {
    const all: BookDockUnitFileRow[] = [];
    for (const [path, content] of Object.entries(files)) {
      await mkdir(dirname(at(path)), { recursive: true });
      await writeFile(at(path), content);
      all.push({ absolutePath: at(path), fileSize: content.length, role: path.endsWith('.jpg') ? 'cover' : 'content' } as BookDockUnitFileRow);
    }
    const [first] = all;
    const format = first.absolutePath.split('.').pop();
    const row = { id, absolutePath: first.absolutePath, fileSize: first.fileSize, format, status: 'ready', updatedAt: new Date(NOW - MINUTE) };
    rows.set(id, { ...row, holdReason: null, embeddedMetadata: null, fetchedMetadata: null, selectedMetadata: null, ...more } as BookDockFileRow);
    units.set(id, all);
  };
  const emma = { embeddedMetadata: { title: 'Emma', authors: ['Jane Austen'] } };
  const shelved = (more: Partial<InLibrary> = {}): InLibrary => ({
    ...{ id: 70, title: 'Emma', authors: ['Jane Austen'], isbns: [], series: null, number: null, language: null, formats: ['epub'] },
    ...more,
  });
  const file = (minutes = 0) => service.fileAll(target, NOW + minutes * MINUTE);
  const reports = () => [...told.values()].map(({ title, how, bookId, otherId, why }) => ({ title, how, bookId, otherId, why }));
  /** Every file in a folder. */
  const inside = async (folder: string) =>
    (await readdir(at(folder), { withFileTypes: true, recursive: true }))
      .filter((entry) => entry.isFile())
      .map((entry) => relative(at(folder), join(entry.parentPath, entry.name)))
      .sort();

  const start = () => {
    service = new FilingService(
      { path: at('drop') },
      { ffprobePath: at('ffprobe') } as never,
      repository as never,
      dock as never,
      ingest as never,
      finalize as never,
      new UploadValidatorService(),
      mover,
      metadata as never,
    );
  };

  beforeEach(async () => {
    vi.resetAllMocks();
    root = await mkdtemp(join(tmpdir(), 'bookduet-filing-'));
    [rows, units, moves, told, library, owners] = [new Map(), new Map(), new Map(), new Map(), [], new Map()];
    target = { id: 4, name: 'Family', readOnly: false, folderId: 40, path: at('library'), allowedFormats: [] };
    await mkdir(at('drop'));
    await mkdir(at('library/Emma'), { recursive: true });
    await writeFile(at('library/Emma/Emma.epub'), 'the text');
    owners.set(at('library/Emma/Emma.epub'), 70);
    // Every recording here has in it what ffprobe says of it.
    await writeFile(at('ffprobe'), '#!/bin/sh\nfor file; do :; done\ngrep "^{" "$file"\n', { mode: 0o755 });
    const nameOf = (id: number) => {
      const { selectedMetadata, format } = rows.get(id)!;
      return `${selectedMetadata?.title}/${selectedMetadata?.title}.${format}`;
    };
    finalize.previewFinalize.mockImplementation((...asked: unknown[]) =>
      Promise.resolve({ items: [{ newName: nameOf((asked[3] as number[])[0]) }] }),
    );
    // BookOrbit takes the files where it was said that they go.
    finalize.finalizeManagedFile.mockImplementation(async (id: number, { joinBook }: { joinBook?: { bookId: number } }) => {
      const bookId = joinBook?.bookId ?? 100 + id;
      for (const { from, to } of moves.get(id)!.files) {
        await mover.linkToPath(from, to);
        await rm(from);
        owners.set(to, bookId);
      }
      return { success: true, bookId };
    });
    dock.findJoinTarget.mockResolvedValue({
      ...{ bookId: 70, status: 'present', storedAsFile: false, folderPath: at('library/Emma'), libraryFolderId: 41 },
    });
    start();
  });
  afterEach(() => rm(root, { recursive: true, force: true }));

  it('files a new book, says so, and takes away the folder it came in', async () => {
    await take(1, { 'drop/new/deep/persuasion.epub': 'text' }, { embeddedMetadata: { title: 'Persuasion', authors: ['Jane Austen'] } });
    await file();
    expect(await inside('library')).toEqual(['Emma/Emma.epub', 'Persuasion/Persuasion.epub']);
    expect(await readdir(at('drop'))).toEqual([]);
    expect(reports()).toEqual([{ title: 'Persuasion', how: 'own', bookId: 101, otherId: null, why: null }]);
    expect([rows.size, moves.size]).toEqual([0, 0]);
  });

  it('puts a recording into the folder of its book, and leaves its cover', async () => {
    library = [shelved()];
    const tags = { album: 'Emma', artist: 'Jane Austen' };
    await take(1, { 'drop/x/CD1/01.mp3': sound(tags), 'drop/x/CD2/01.mp3': sound(tags), 'drop/x/cover.jpg': 'x' });
    await file();
    expect(await inside('library')).toEqual(['Emma/CD1/01.mp3', 'Emma/CD2/01.mp3', 'Emma/Emma.epub']);
    expect(await inside('drop')).toEqual(['x/cover.jpg']);
    expect(repository.withoutSidecars).toHaveBeenCalledWith(1);
    expect(finalize.finalizeManagedFile).toHaveBeenCalledWith(1, expect.objectContaining({ libraryId: 4, folderId: 41 }));
    expect(reports()).toMatchObject([{ title: 'Emma', how: 'joined', bookId: 70 }]);
  });

  it('asks when the book has no folder of its own', async () => {
    library = [shelved()];
    dock.findJoinTarget.mockResolvedValue({ bookId: 70, status: 'present', storedAsFile: true });
    await take(1, { 'drop/a.m4b': sound({ title: 'Emma (Unabridged)', artist: 'Jane Austen' }) });
    owners.clear();
    await file();
    expect(reports()).toMatchObject([{ title: 'Emma', how: 'asked', bookId: 101, otherId: 70 }]);
  });

  it('keeps a second copy where it is, unless somebody wants both', async () => {
    library = [shelved()];
    await take(1, { 'drop/emma.epub': 'text' }, emma);
    await file();
    expect(await inside('drop')).toEqual(['emma.epub']);
    expect(reports()).toMatchObject([{ how: 'there', bookId: 70 }]);
    expect(rows.get(1)).toMatchObject({ holdReason: 'duplicate', holdDetail: { libraryId: 4, libraryName: 'Family', bookId: 70 } });

    await file(1);
    expect(finalize.finalizeManagedFile).not.toHaveBeenCalled();
    rows.set(1, { ...rows.get(1)!, holdReason: null, holdDetail: { keepBoth: true } as never });
    await file(2);
    expect(await inside('library')).toEqual(['Emma (2)/Emma (2).epub', 'Emma/Emma.epub']);
  });

  it('believes the file, and what was found online only when that is of the same book', async () => {
    const embeddedMetadata = { title: 'Wraith', authors: ['M.R. Forbes'] };
    const other = { title: 'Wraith', authors: ['Phoebe North'], description: 'Another book' };
    await take(1, { 'drop/a.epub': 'text' }, { embeddedMetadata, fetchedMetadata: { ...other, authors: ['M. R. Forbes'], description: 'It' } });
    await take(2, { 'drop/b.epub': 'text' }, { embeddedMetadata, fetchedMetadata: other, confidence: 90 } as never);
    const described: unknown[] = [];
    finalize.finalizeManagedFile.mockImplementation((id: number) => {
      described.push(rows.get(id));
      return Promise.resolve({ success: false });
    });
    await file();
    expect(described).toMatchObject([
      { selectedMetadata: { title: 'Wraith', authors: ['M.R. Forbes'], description: 'It' } },
      { selectedMetadata: { authors: ['M.R. Forbes'] }, fetchedMetadata: null, confidence: null },
    ]);
    expect(described[1]).not.toHaveProperty('selectedMetadata.description');
  });

  it('has everything read once after a start, and lets a recording wait for the texts', async () => {
    await take(1, { 'drop/emma.epub': 'text' }, { ...emma, status: 'extracting' });
    await take(2, { 'drop/a.m4b': sound({ title: 'Emma' }) });
    await file();
    await file();
    expect(ingest.queuePlacedFile.mock.calls).toEqual([[at('drop/emma.epub')]]);
    expect(rows.size).toBe(2);
    // Nothing was read for long, so nothing will be, and it is asked for again.
    await file(11);
    expect(ingest.queuePlacedFile).toHaveBeenCalledTimes(2);
    expect([...rows.keys()]).toEqual([1]);
  });

  it('says once that a book is broken', async () => {
    await take(1, { 'drop/emma.epub': 'text' }, { ...emma, status: 'error' });
    await file();
    expect(reports()).toMatchObject([{ title: 'Emma', how: 'broken' }]);
    const tell = vi.spyOn(repository, 'tell');
    await file(1);
    expect(tell).not.toHaveBeenCalled();
    expect(await inside('drop')).toEqual(['emma.epub']);
    tell.mockRestore();
  });

  it('writes over nothing in the folder of the book', async () => {
    library = [shelved()];
    await writeFile(at('library/Emma/Emma.m4b'), 'mine');
    await take(1, { 'drop/a.m4b': sound({ title: 'Emma', artist: 'Jane Austen' }) });
    await file();
    expect(await readFile(at('library/Emma/Emma.m4b'), 'utf8')).toBe('mine');
    expect(await inside('drop')).toEqual(['a.m4b']);
    expect(reports()).toMatchObject([{ how: 'failed', why: 'taken' }]);
    // Whoever takes it away has the recording filed, a minute later at most.
    await rm(at('library/Emma/Emma.m4b'));
    await file();
    expect(reports()).toMatchObject([{ how: 'failed' }]);
    await file(1);
    expect(reports()).toMatchObject([{ how: 'joined', bookId: 70 }]);
  });

  it('says when the library takes no such files', async () => {
    target = { ...target, allowedFormats: [' EPUB '] };
    await take(1, { 'drop/emma.epub': 'text' }, emma);
    await take(2, { 'drop/b.pdf': 'text' }, { embeddedMetadata: { title: 'Persuasion' } });
    await file();
    expect(reports()).toMatchObject([
      { title: 'Emma', how: 'own' },
      { title: 'Persuasion', how: 'failed', why: 'format' },
    ]);
  });

  it('says that it failed when BookOrbit does, or has no place for it', async () => {
    finalize.finalizeManagedFile.mockResolvedValue({ success: false, message: 'no' });
    await take(1, { 'drop/emma.epub': 'text' }, emma);
    await file();
    expect(reports()).toMatchObject([{ how: 'failed', bookId: null, why: null }]);
    told.clear();
    finalize.finalizeManagedFile.mockClear();
    finalize.previewFinalize.mockResolvedValue({ items: [] });
    await file(1);
    expect(reports()).toMatchObject([{ how: 'failed' }]);
    expect(finalize.finalizeManagedFile).not.toHaveBeenCalled();
    expect(await inside('drop')).toEqual(['emma.epub']);
  });

  it('forgets a book when a chapter was taken out, but not for a cover', async () => {
    await take(1, { 'drop/a/1.mp3': sound({ album: 'A' }), 'drop/a/2.mp3': sound({ album: 'A' }) });
    await take(2, { 'drop/b/1.mp3': sound({ album: 'B' }), 'drop/b/cover.jpg': 'x' });
    await rm(at('drop/a/2.mp3'));
    await rm(at('drop/b/cover.jpg'));
    await file();
    expect(repository.withoutFiles.mock.calls).toEqual([[2, [at('drop/b/cover.jpg')]]]);
    expect(reports()).toMatchObject([{ title: 'B', how: 'own' }]);
    expect([rows.size, await inside('drop')]).toEqual([0, ['a/1.mp3']]);
  });

  describe('after a stop in the middle', () => {
    const chapters = ['1.mp3', '2.mp3'];
    beforeEach(async () => {
      library = [shelved()];
      await take(1, Object.fromEntries(chapters.map((name) => [`drop/x/${name}`, sound({ album: 'Emma', artist: 'Jane Austen' })])));
      const files = chapters.map((name, n) => ({ from: at(`drop/x/${name}`), to: at(`library/Emma/${name}`), size: units.get(1)![n].fileSize }));
      moves.set(1, { dockFileId: 1, files, drop: { mark: 'mark', title: 'Emma', author: 'Jane Austen', how: 'joined', bookId: 70 }, isBack: false });
    });
    const move = (name: string) => mover.linkToPath(at(`drop/x/${name}`), at(`library/Emma/${name}`)).then(() => rm(at(`drop/x/${name}`)));

    it('only says so when all was done, and describes the book when that was missing', async () => {
      for (const name of chapters) {
        await move(name);
        owners.set(at(`library/Emma/${name}`), 70);
      }
      rows.set(1, { ...rows.get(1)!, selectedMetadata: { title: 'Emma', authors: ['Jane Austen'] } });
      repository.hasTitle.mockResolvedValue(false);
      await file();
      expect(finalize.finalizeManagedFile).not.toHaveBeenCalled();
      expect(metadata.extractAndSave).toHaveBeenCalledWith(70, at('library/Emma/1.mp3'), 'mp3');
      expect(metadata.replaceAuthors).toHaveBeenCalledWith(70, [{ name: 'Jane Austen', sortName: null }]);
      expect(repository.call).toHaveBeenCalledWith(70, expect.objectContaining({ title: 'Emma' }));
      expect(reports()).toMatchObject([{ how: 'joined', bookId: 70 }]);
      expect([rows.size, moves.size, await readdir(at('drop'))]).toEqual([0, 0, []]);
    });

    it('brings back what was moved, and then moves all of it to the same book', async () => {
      await move('1.mp3');
      await mover.linkToPath(at('drop/x/2.mp3'), at('library/Emma/2.mp3'));
      // The library would not find the book any more, but it is written down.
      library = [];
      finalize.finalizeManagedFile.mockResolvedValueOnce({ success: false });
      await file();
      expect(moves.get(1)).toMatchObject({ isBack: true });
      expect(await inside('drop')).toEqual(['x/1.mp3', 'x/2.mp3']);
      expect(await inside('library')).toEqual(['Emma/Emma.epub']);
      await file(1);
      expect(await inside('library')).toEqual(['Emma/1.mp3', 'Emma/2.mp3', 'Emma/Emma.epub']);
      expect(reports()).toMatchObject([{ how: 'joined', bookId: 70 }]);
    });

    it('leaves a file of somebody else that has the same size', async () => {
      const other = 'x'.repeat(units.get(1)![0].fileSize!);
      await writeFile(at('library/Emma/1.mp3'), other);
      await file();
      expect(await readFile(at('library/Emma/1.mp3'), 'utf8')).toBe(other);
      expect(await inside('drop')).toEqual(['x/1.mp3', 'x/2.mp3']);
    });

    it('begins anew when nothing was moved yet', async () => {
      // So it is asked anew where it belongs, and the book may be gone by now.
      library = [];
      await file();
      expect(reports()).toMatchObject([{ how: 'own', bookId: 101 }]);
    });
  });

  it('does not take a file for a new book that BookOrbit could copy but not take away', async () => {
    await take(1, { 'drop/emma.epub': 'text' }, emma);
    finalize.finalizeManagedFile.mockResolvedValue({ success: true, bookId: 101 });
    await file();
    const { size, ctimeMs } = await stat(at('drop/emma.epub'));
    expect(told.get(markOf({ path: at('drop/emma.epub'), size, changed: ctimeMs }))).toMatchObject({ how: 'there', bookId: 101 });
  });
});
