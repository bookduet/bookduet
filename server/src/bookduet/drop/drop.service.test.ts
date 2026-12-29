import { chmod, mkdir, mkdtemp, readdir, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { basename, dirname, join, relative } from 'node:path';

import { UploadStorageService } from '../../modules/upload/upload-storage.service';
import type { NewDrop, Target } from './drop.repository';
import { DropService, theOne } from './drop.service';

const MINUTE = 60_000;
/** What ffprobe says of a recording. */
const sound = (tags: Record<string, string> = {}, seconds = 600, stream: object = {}) =>
  JSON.stringify({ format: { format_name: 'mov,mp4', duration: `${seconds}`, tags }, streams: [{ codec_type: 'audio', ...stream }] });
const PDF = '%PDF-1.4 a book %%EOF';

describe('Looking what is in the drop folder', () => {
  let root: string;
  let service: DropService;
  let library: Target;
  /** What was told, and what BookOrbit has, by path. */
  let told: Map<string, NewDrop>;
  let claimed: Map<string, { files: { path: string; role: string; at: number | null }[] }>;
  const repository = {
    libraries: vi.fn(),
    chosen: vi.fn(),
    folders: vi.fn(),
    isBeingRead: vi.fn(),
    told: (marks: string[]) => Promise.resolve(new Set(marks.filter((mark) => told.has(mark) && told.get(mark)!.how !== 'failed'))),
    tell: (drop: NewDrop) => Promise.resolve(void told.set(drop.mark, drop)),
    untell: (mark: string) => Promise.resolve(void told.delete(mark)),
  };
  const dock = {
    findClaimedPaths: (paths: string[]) => {
      const all = new Set([...claimed.values()].flatMap(({ files }) => files.map((file) => file.path)));
      return Promise.resolve(new Set(paths.filter((path) => all.has(inDrop(path)))));
    },
    createUnit: vi.fn(),
  };
  const ingest = { queuePlacedFile: vi.fn() };
  const filing = { fileAll: vi.fn() };
  const settings = { isBookDockPaused: vi.fn() };
  const drop = () => join(root, 'drop');
  const inDrop = (path: string) => relative(drop(), path);
  const put = async (files: Record<string, string>) => {
    for (const [path, content] of Object.entries(files)) {
      await mkdir(dirname(join(drop(), path)), { recursive: true });
      await writeFile(join(drop(), path), content);
    }
  };
  /** Looks as if so many minutes had passed since the copying. */
  const sweep = (minutes = 2) => service.sweep(Date.now() + minutes * MINUTE);
  const units = () => Object.fromEntries([...claimed].map(([path, { files }]) => [path, files.map((file) => file.path)]));
  const reports = () => [...told.values()].map(({ title, how, why }) => [title, how, ...(why ? [why] : [])]);

  beforeEach(async () => {
    vi.resetAllMocks();
    root = await mkdtemp(join(tmpdir(), 'bookduet-sweep-'));
    [told, claimed] = [new Map(), new Map()];
    library = { id: 4, name: 'Family', readOnly: false, folderId: 40, path: join(root, 'library'), allowedFormats: [] };
    await mkdir(library.path);
    // Every recording here has in it what ffprobe says of it.
    const ffprobePath = join(root, 'ffprobe');
    await writeFile(ffprobePath, '#!/bin/sh\nfor file; do :; done\ngrep "^{" "$file"\n', { mode: 0o755 });
    repository.libraries.mockResolvedValue([library]);
    repository.chosen.mockResolvedValue(null);
    repository.folders.mockResolvedValue([library.path]);
    repository.isBeingRead.mockResolvedValue(false);
    settings.isBookDockPaused.mockResolvedValue(false);
    dock.createUnit.mockImplementation(({ absolutePath }, files: { absolutePath: string; role: string; sortOrder: number | null }[]) => {
      claimed.set(inDrop(absolutePath), { files: files.map((file) => ({ path: inDrop(file.absolutePath), role: file.role, at: file.sortOrder })) });
      return Promise.resolve();
    });
    service = new DropService(
      { path: drop() },
      { ffprobePath } as never,
      { bookDockPath: join(root, 'dock') } as never,
      repository as never,
      dock as never,
      ingest as never,
      filing as never,
      new UploadStorageService({} as never),
      settings as never,
    );
  });
  afterEach(() => rm(root, { recursive: true, force: true }));

  describe('where the books go', () => {
    it('is the only library there can be', async () => {
      expect(await service.target()).toEqual(library);
    });

    it.each([
      ['inside', () => repository.folders.mockResolvedValue([library.path, join(root, 'drop/books')])],
      ['library', () => repository.libraries.mockResolvedValue([library, { ...library, id: 5 }])],
      ['locked', () => repository.libraries.mockResolvedValue([{ ...library, path: join(root, 'away') }])],
      ['paused', () => settings.isBookDockPaused.mockResolvedValue(true)],
      ['reading', () => repository.isBeingRead.mockResolvedValue(true)],
    ])('is nowhere for now: %s', async (problem, arrange) => {
      arrange();
      expect(await service.target()).toBe(problem);
      await put({ 'a.pdf': PDF });
      await sweep();
      expect(units()).toEqual({});
      expect(filing.fileAll).not.toHaveBeenCalled();
    });

    it('is the library that was chosen, and never one that is only read', () => {
      const [one, other, fixed] = [library, { ...library, id: 5 }, { ...library, id: 6, readOnly: true }];
      expect([theOne([one, other], 5), theOne([one, other], null), theOne([one, fixed], null), theOne([one, fixed], 6), theOne([], null)]).toEqual([
        other,
        null,
        one,
        null,
        null,
      ]);
    });
  });

  it('makes the folder, unless that would be in a library', async () => {
    repository.libraries.mockResolvedValue([]);
    repository.folders.mockResolvedValue([root]);
    await sweep();
    expect(await readdir(root)).not.toContain('drop');
    repository.folders.mockResolvedValue([]);
    await sweep();
    expect(await readdir(root)).toContain('drop');
  });

  it('hands over a book with its chapters in order and its cover, for the library alone', async () => {
    await put({ 'Dune/2.mp3': sound({ album: 'Dune' }), 'Dune/10.mp3': sound({ album: 'Dune' }), 'Dune/cover.jpg': 'x', 'Emma.pdf': PDF });
    await sweep();
    expect(units()).toEqual({ 'Dune/2.mp3': ['Dune/2.mp3', 'Dune/10.mp3', 'Dune/cover.jpg'], 'Emma.pdf': ['Emma.pdf'] });
    expect(claimed.get('Dune/2.mp3')!.files.map(({ role, at }) => [role, at])).toEqual([
      ['content', 0],
      ['content', 1],
      ['cover', null],
    ]);
    expect(dock.createUnit).toHaveBeenCalledWith(
      expect.objectContaining({ targetLibraryId: 4, targetFolderId: 40, autoFinalizeSuppressed: true, status: 'pending' }),
      expect.anything(),
    );
    expect(ingest.queuePlacedFile.mock.calls.map(([path]) => inDrop(path as string)).sort()).toEqual(['Dune/2.mp3', 'Emma.pdf']);
    expect(filing.fileAll).toHaveBeenCalledWith(library, expect.any(Number));
  });

  it('waits until the copying has ended', async () => {
    await put({ 'a.pdf': PDF });
    await sweep(0);
    expect(units()).toEqual({});
    await sweep();
    expect(units()).toEqual({ 'a.pdf': ['a.pdf'] });
  });

  it('hands over nothing twice', async () => {
    await put({ 'a.pdf': PDF, 'half.pdf': '%PDF-1.4 a bo' });
    await sweep();
    await sweep();
    expect(dock.createUnit).toHaveBeenCalledTimes(1);
    expect(reports()).toEqual([['half.pdf', 'broken']]);
  });

  it('says of a recording that it is locked or broken, and takes the others', async () => {
    await put({ 'A/bought.m4b': sound({}, 600, { codec_tag_string: 'aavd' }), 'B/half.m4b': 'x', 'C/fine.m4b': sound({ title: 'Emma' }) });
    await sweep();
    expect(reports().sort()).toEqual([
      ['bought.m4b', 'locked'],
      ['half.m4b', 'broken'],
    ]);
    expect(units()).toEqual({ 'C/fine.m4b': ['C/fine.m4b'] });
  });

  it('unwraps an MP4 with only sound, and takes it once it is an M4B', async () => {
    await put({ 'Emma/Emma.mp4': sound({ album: 'Emma' }), 'film.mp4': sound({}, 600, { codec_type: 'video', codec_name: 'h264' }) });
    await sweep();
    expect(await readdir(join(drop(), 'Emma'))).toEqual(['Emma.m4b']);
    expect(units()).toEqual({});
    await sweep();
    expect(units()).toEqual({ 'Emma/Emma.m4b': ['Emma/Emma.m4b'] });
    expect(reports()).toEqual([['film.mp4', 'broken']]);
  });

  it('leaves an MP4 alone when an M4B of its name is beside it', async () => {
    await put({ 'Emma/Emma.mp4': sound({ album: 'Emma' }), 'Emma/Emma.m4b': sound({ album: 'Emma' }) });
    await sweep();
    expect((await readdir(join(drop(), 'Emma'))).sort()).toEqual(['Emma.m4b', 'Emma.mp4']);
    expect(reports()).toEqual([['Emma.mp4', 'failed', 'beside']]);
  });

  // Whoever is root may do everything.
  it.skipIf(process.getuid?.() === 0)('waits for the chapter it may not read, and takes the book when it may', async () => {
    await put({ 'Dune/1.mp3': sound({ album: 'Dune' }), 'Dune/2.mp3': sound({ album: 'Dune' }), 'Emma/a.mp3': sound({ album: 'Emma' }) });
    await chmod(join(drop(), 'Dune/2.mp3'), 0o000);
    await sweep();
    expect(units()).toEqual({ 'Emma/a.mp3': ['Emma/a.mp3'] });
    expect(reports()).toEqual([['2.mp3', 'failed', 'unreadable']]);
    await chmod(join(drop(), 'Dune/2.mp3'), 0o600);
    await sweep(5);
    expect(units()).toMatchObject({ 'Dune/1.mp3': ['Dune/1.mp3', 'Dune/2.mp3'] });
    expect(reports()).toEqual([]);
  });

  it('tries later when BookOrbit fails, and lets the other folders go on', async () => {
    await put({ 'A/a.pdf': PDF, 'B/b.pdf': PDF });
    const claim = dock.createUnit.getMockImplementation()!;
    dock.createUnit.mockImplementation((row: { absolutePath: string }, files) =>
      basename(row.absolutePath) === 'a.pdf' ? Promise.reject(new Error('no connection')) : claim(row, files),
    );
    await sweep();
    expect(units()).toEqual({ 'B/b.pdf': ['B/b.pdf'] });
    dock.createUnit.mockImplementation(claim);
    await sweep(2);
    expect(Object.keys(units())).toEqual(['B/b.pdf']);
    await sweep(4);
    expect(Object.keys(units())).toEqual(['B/b.pdf', 'A/a.pdf']);
  });

  it('looks once at a time', async () => {
    await put({ 'a.pdf': PDF });
    await Promise.all([sweep(), sweep()]);
    expect(filing.fileAll).toHaveBeenCalledTimes(1);
  });
});
