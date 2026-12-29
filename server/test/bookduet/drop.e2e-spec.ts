import { execFile } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { existsSync } from 'node:fs';
import { copyFile, mkdir, mkdtemp, readFile, realpath, rm, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { basename, dirname, join } from 'node:path';
import { promisify } from 'node:util';
import { eq } from 'drizzle-orm';
import { vi } from 'vitest';

import { drops } from '../../src/bookduet/db/schema';
import type { DropService } from '../../src/bookduet/drop/drop.service';
import { authors, bookAuthors, bookDockFiles, bookFiles, bookMetadata, books, bookNarrators } from '../../src/db/schema';
import { loadLibraryBookState, seedLibrary, triggerAndWaitForLibraryScan } from '../e2e/app-harness';
import type { World } from './world';

const installed = createRequire(__filename);
const FFMPEG = (installed('@ffmpeg-installer/ffmpeg') as { path: string }).path;
const FFPROBE = (installed('@ffprobe-installer/ffprobe') as { path: string }).path;
const SAMPLES = join(__dirname, '../../../android/bookduet/test-resources/samples');
/** As if a copy had ended a while ago. */
const LATER = 120_000;

/** What the sites say to a search for a book. */
const ONLINE: Record<string, object> = {
  Wraith: { title: 'WRAITH', authors: ['M.R. Forbes'], description: 'A starship is found.' },
  'Город под снегом': { title: 'Шёлковый город под снегом', authors: ['Анна Ладожская'], description: 'Another book.' },
};

describe('The drop folder', () => {
  let world: World;
  let service: DropService;
  let root: string;
  let drop: string;
  let library: { libraryId: number; libraryFolderId: number };

  const inDrop = (path: string) => join(drop, path);
  const inLibrary = (path: string) => join(root, 'library', path);

  /** An audio file with these tags. [pitch] makes it another recording. */
  const record = async (path: string, tags: Record<string, string>, pitch = 440) => {
    await mkdir(dirname(path), { recursive: true });
    const said = Object.entries(tags).flatMap(([name, value]) => ['-metadata', `${name}=${value}`]);
    const codec = path.endsWith('.mp3') ? ['-c:a', 'libmp3lame'] : ['-c:a', 'aac', '-f', 'mp4'];
    await promisify(execFile)(FFMPEG, ['-v', 'error', '-f', 'lavfi', '-i', `sine=frequency=${pitch}:duration=2`, ...said, ...codec, path]);
  };

  /** A book as Calibre keeps it: a folder of its own, with a cover and a description beside it. */
  const shelve = async (title: string, author: string, format = 'fb2') => {
    const folder = inLibrary(`${author}/${title.replace(/[:?]/g, '_')} (${randomUUID().slice(0, 4)})`);
    await mkdir(folder, { recursive: true });
    const file = join(folder, `book.${format}`);
    await copyFile(join(SAMPLES, `town.${format}`), file);
    await writeFile(join(folder, 'cover.jpg'), 'the cover of the book');
    const [book] = await world.db
      .insert(books)
      .values({ ...library, folderPath: folder, status: 'present' })
      .returning();
    const [row] = await world.db
      .insert(bookFiles)
      .values({
        bookId: book.id,
        libraryFolderId: library.libraryFolderId,
        absolutePath: file,
        relPath: file.slice(inLibrary('').length),
        format,
        role: 'content',
        ino: BigInt(book.id),
        sizeBytes: 10,
        mtime: new Date(),
      })
      .returning();
    await world.db.update(books).set({ primaryFileId: row.id }).where(eq(books.id, book.id));
    await world.db.insert(bookMetadata).values({ bookId: book.id, title });
    await world.db.insert(authors).values({ name: author }).onConflictDoNothing();
    const by = (await world.db.select().from(authors)).find((each) => each.name === author)!;
    await world.db.insert(bookAuthors).values({ bookId: book.id, authorId: by.id });
    return { id: book.id, folder };
  };

  const told = async (title: string) => (await world.db.select().from(drops)).filter((each) => each.title === title);
  const filesOf = async (bookId: number) =>
    (await world.db.select().from(bookFiles).where(eq(bookFiles.bookId, bookId))).map((file) => file.absolutePath).sort();

  /** Sweeps until that many more books were dealt with. */
  const settle = async (more: number) => {
    const before = (await world.db.select().from(drops)).length;
    await vi.waitFor(
      async () => {
        await service.sweep(Date.now() + LATER);
        expect(await world.db.select().from(drops)).toHaveLength(before + more);
      },
      { timeout: 40_000, interval: 200 },
    );
  };

  beforeAll(async () => {
    root = await realpath(await mkdtemp(join(tmpdir(), 'bookduet-drop-')));
    drop = join(root, 'drop');
    await mkdir(drop);
    await mkdir(join(root, 'library'));
    vi.stubEnv('BOOKDUET_DROP_PATH', drop);
    vi.stubEnv('FFMPEG_PATH', FFMPEG);
    vi.stubEnv('FFPROBE_PATH', FFPROBE);
    // Loaded only now: they read where ffmpeg is as they load.
    const { createWorld } = await import('./world');
    const { DropService: Service } = await import('../../src/bookduet/drop/drop.service');
    world = await createWorld({ realMetadata: true });
    service = world.app.get(Service, { strict: false });
    const { MetadataFetchPipeline } = await import('../../src/modules/metadata-fetch/metadata-fetch-pipeline');
    const online = { sources: {}, providerIds: {}, diagnostics: {}, cache: {} };
    const search = ({ title }: { title?: string }) => ({
      ...online,
      resolved: ONLINE[Object.keys(ONLINE).find((each) => title?.startsWith(each)) ?? ''] ?? {},
    });
    world.app.get(MetadataFetchPipeline, { strict: false }).runWithSources = vi.fn().mockImplementation(search);
    library = await seedLibrary(world.db, { rootPath: join(root, 'library'), mode: 'book_per_folder', name: 'Family' });
  }, 90_000);

  afterAll(async () => {
    await world?.close();
    vi.unstubAllEnvs();
    if (root) await rm(root, { recursive: true, force: true });
  });

  it('sorts a folder of unrelated audiobooks: to its book, on its own, or with a question', async () => {
    const worlds = await shelve('All These Worlds (Bobiverse Book 3)', 'Dennis Taylor');
    const river = await shelve("Heaven's River", 'Dennis E. Taylor');
    const tags = {
      album: 'All These Worlds: Bobiverse, Book 3',
      album_artist: 'Dennis E. Taylor',
      artist: 'Dennis E. Taylor',
      composer: 'Ray Porter',
    };
    await record(inDrop('fromKindle/AllTheseWorlds_ep6.m4b'), tags);
    await record(inDrop('fromKindle/HeavensRiver_ep7.m4b'), { album: "Heaven's River: Bobiverse, Book 4", artist: 'Dennis E. Taylor' }, 500);
    await record(inDrop('fromKindle/Wraith_ep7.m4b'), { album: 'Wraith: The Convergence War, Book 1', artist: 'M.R. Forbes' }, 600);
    await settle(3);

    expect(await told('All These Worlds')).toMatchObject([{ how: 'joined', bookId: worlds.id, otherId: null }]);
    const audio = (await filesOf(worlds.id)).find((file) => file.endsWith('.m4b'));
    expect(dirname(audio!)).toBe(worlds.folder);
    expect(await readFile(join(worlds.folder, 'cover.jpg'), 'utf8')).toBe('the cover of the book');
    // What the book already said stays, and the recording adds who reads it.
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, worlds.id))).toMatchObject([
      { title: 'All These Worlds (Bobiverse Book 3)' },
    ]);
    expect(await world.db.select().from(bookNarrators).where(eq(bookNarrators.bookId, worlds.id))).toHaveLength(1);

    const [asked] = await told("Heaven's River");
    expect(asked).toMatchObject({ how: 'asked', otherId: river.id });
    expect(asked.bookId).not.toBe(river.id);
    expect(await filesOf(river.id)).toHaveLength(1);

    const [own] = await told('Wraith');
    expect(own).toMatchObject({ how: 'own', otherId: null });
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, own.bookId!))).toMatchObject([
      { title: 'Wraith', seriesName: 'The Convergence War', seriesIndex: '1', description: 'A starship is found.' },
    ]);
    expect(existsSync(inDrop('fromKindle'))).toBe(false);
  }, 60_000);

  it('leaves a second copy where it is, and says that the book has one', async () => {
    await record(inDrop('Again.m4b'), { album: 'All These Worlds: Bobiverse, Book 3', artist: 'Dennis E. Taylor' });
    await settle(1);
    expect((await told('All These Worlds')).map((each) => each.how).sort()).toEqual(['joined', 'there']);
    expect(existsSync(inDrop('Again.m4b'))).toBe(true);
    const rows = await world.db
      .select()
      .from(bookDockFiles)
      .where(eq(bookDockFiles.absolutePath, inDrop('Again.m4b')));
    expect(rows).toMatchObject([{ holdReason: 'duplicate', autoFinalizeSuppressed: false }]);
    await service.sweep(Date.now() + LATER);
    expect(await told('All These Worlds')).toHaveLength(2);
  }, 60_000);

  it('does not touch what is still being copied', async () => {
    await record(inDrop('Slow/01.mp3'), { album: 'Slow', artist: 'Somebody Else' });
    await service.sweep(Date.now());
    await service.sweep(Date.now() + 30_000);
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, inDrop('Slow/01.mp3'))),
    ).toEqual([]);
    await settle(1);
    expect(await told('Slow')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('brings a folder of chapters on several discs to its book, and deletes no cover', async () => {
    const house = await shelve('Холодный дом', 'Чарльз Диккенс');
    for (const [disc, name] of [
      ['CD 1', '01.mp3'],
      ['CD 1', '02.mp3'],
      ['CD 2', '01.mp3'],
    ]) {
      await record(inDrop(`Диккенс/${disc}/${name}`), { album: 'Холодный дом', artist: 'Чарльз Диккенс', title: `Глава ${disc} ${name}` });
    }
    await writeFile(inDrop('Диккенс/cover.jpg'), 'another cover');
    await settle(1);
    expect(await told('Холодный дом')).toMatchObject([{ how: 'joined', bookId: house.id }]);
    const tracks = (await filesOf(house.id)).filter((file) => file.endsWith('.mp3'));
    expect(tracks.map((file) => file.slice(house.folder.length + 1))).toEqual(['CD 1/01.mp3', 'CD 1/02.mp3', 'CD 2/01.mp3']);
    expect(await readFile(inDrop('Диккенс/cover.jpg'), 'utf8')).toBe('another cover');
    expect(await readFile(join(house.folder, 'cover.jpg'), 'utf8')).toBe('the cover of the book');
  }, 60_000);

  it('makes one book of a text and a recording that come together', async () => {
    await mkdir(inDrop('Both'));
    await copyFile(join(SAMPLES, 'town.epub'), inDrop('Both/town.epub'));
    const { MetadataExtractionService } = await import('../../src/modules/metadata/metadata-extraction.service');
    const { metadata } = await world.app.get(MetadataExtractionService, { strict: false }).extractWithCoverFallback(inDrop('Both/town.epub'), 'epub');
    await record(inDrop('Both/town.m4b'), { album: metadata!.title!, artist: metadata!.authors[0].name });
    await settle(2);
    const [text, audio] = await told(metadata!.title!);
    expect([text.how, audio.how]).toEqual(['own', 'joined']);
    expect(audio.bookId).toBe(text.bookId);
    // What a site found is another book, so nothing of it is taken.
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, text.bookId!))).toMatchObject([
      { title: metadata!.title, description: null },
    ]);
    expect((await filesOf(text.bookId!)).map((file) => file.split('.').pop())).toEqual(['epub', 'm4b']);
  }, 60_000);

  it('takes an MP4 for an M4B, and says of an encrypted one that nothing can play it', async () => {
    await record(inDrop('Plain.mp4'), { album: 'Plain', artist: 'Somebody Else' });
    await settle(1);
    const [plain] = await told('Plain');
    expect((await filesOf(plain.bookId!)).map((file) => basename(file).split('.').pop())).toEqual(['m4b']);

    await record(join(root, 'open.mp4'), { album: 'Legion', artist: 'Dennis E. Taylor' });
    const bytes = await readFile(join(root, 'open.mp4'));
    bytes.write('aavd', bytes.indexOf('mp4a'), 'latin1');
    await writeFile(inDrop('Legion.mp4'), bytes);
    await writeFile(inDrop('Torn.m4b'), bytes.subarray(0, 200));
    await settle(2);
    expect(await told('Legion.mp4')).toMatchObject([{ how: 'locked', bookId: null }]);
    expect(await told('Torn.m4b')).toMatchObject([{ how: 'broken', bookId: null }]);
    expect([existsSync(inDrop('Legion.mp4')), existsSync(inDrop('Torn.m4b'))]).toEqual([true, true]);
  }, 60_000);

  it('leaves the library as a scan would make it', async () => {
    const state = async () =>
      // The covers put there by hand are new to the scan.
      (await loadLibraryBookState(world.db, library.libraryId)).map((book) => ({
        ...book,
        filePaths: book.filePaths.filter((path) => !path.endsWith('cover.jpg')),
      }));
    const before = await state();
    await triggerAndWaitForLibraryScan(world, library.libraryId);
    expect(await state()).toEqual(before);
  }, 60_000);

  it('waits while the library is read-only', async () => {
    const { libraries } = await import('../../src/db/schema');
    await world.db.update(libraries).set({ readOnly: true }).where(eq(libraries.id, library.libraryId));
    await record(inDrop('Later.m4b'), { album: 'Later', artist: 'Somebody Else' });
    await service.sweep(Date.now() + LATER);
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, inDrop('Later.m4b'))),
    ).toEqual([]);
    await world.db.update(libraries).set({ readOnly: false }).where(eq(libraries.id, library.libraryId));
    await settle(1);
    expect(await told('Later')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('takes nothing while a library is in the drop folder', async () => {
    const { libraryFolders } = await import('../../src/db/schema');
    const { libraryId } = await seedLibrary(world.db, { rootPath: inDrop('Inside'), mode: 'book_per_file', name: 'Inside' });
    await record(inDrop('Mine.m4b'), { album: 'Mine', artist: 'Somebody Else' });
    await service.sweep(Date.now() + LATER);
    expect(await told('Mine')).toEqual([]);
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, inDrop('Mine.m4b'))),
    ).toEqual([]);
    await world.db.delete(libraryFolders).where(eq(libraryFolders.libraryId, libraryId));
    await settle(1);
    expect(await told('Mine')).toMatchObject([{ how: 'own' }]);
  }, 60_000);
});
