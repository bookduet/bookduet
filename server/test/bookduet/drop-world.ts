import { execFile } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { copyFile, mkdir, mkdtemp, realpath, rm, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { promisify } from 'node:util';
import { eq } from 'drizzle-orm';
import { vi } from 'vitest';

import { drops } from '../../src/bookduet/db/schema';
import { authors, bookAuthors, bookDockFiles, bookFiles, bookMetadata, books, libraries } from '../../src/db/schema';
import { seedLibrary } from '../e2e/app-harness';

const installed = createRequire(__filename);
export const FFMPEG = (installed('@ffmpeg-installer/ffmpeg') as { path: string }).path;
const FFPROBE = (installed('@ffprobe-installer/ffprobe') as { path: string }).path;
export const SAMPLES = join(__dirname, '../../../android/bookduet/test-resources/samples');
/** As if a copy had ended a while ago. */
const LATER = 120_000;

/** What the sites say to a search for a book. */
const ONLINE: Record<string, object> = {
  'Ninth Wave': { title: 'Ninth Wave', authors: ['Ann First'], seriesName: 'Waves', seriesIndex: 9, publishedYear: 1999 },
  Wraith: { title: 'WRAITH', authors: ['M.R. Forbes'], description: 'A starship is found.' },
  'Город под снегом': { title: 'Шёлковый город под снегом', authors: ['Анна Ладожская'], description: 'Another book.' },
};

export type DropWorld = Awaited<ReturnType<typeof createDropWorld>>;

/** A server with one library, and a drop folder that is looked at only when told. */
export async function createDropWorld() {
  const root = await realpath(await mkdtemp(join(tmpdir(), 'bookduet-drop-')));
  const drop = join(root, 'drop');
  await mkdir(drop);
  await mkdir(join(root, 'library'));
  vi.stubEnv('BOOKDUET_DROP_PATH', drop);
  vi.stubEnv('FFMPEG_PATH', FFMPEG);
  vi.stubEnv('FFPROBE_PATH', FFPROBE);
  // Loaded only now: they read where ffmpeg is as they load.
  const { createWorld } = await import('./world');
  const { DropService: Service } = await import('../../src/bookduet/drop/drop.service');
  const world = await createWorld({ realMetadata: true });
  // Other tests use the same database.
  const empty = async () => {
    await world.db.delete(bookDockFiles);
    await world.db.delete(libraries);
  };
  await empty();
  const service = world.app.get(Service, { strict: false });
  const { MetadataFetchPipeline } = await import('../../src/modules/metadata-fetch/metadata-fetch-pipeline');
  const online = { sources: {}, providerIds: {}, diagnostics: {}, cache: {} };
  const search = ({ title }: { title?: string }) => ({
    ...online,
    resolved: ONLINE[Object.keys(ONLINE).find((each) => title?.startsWith(each)) ?? ''] ?? {},
  });
  world.app.get(MetadataFetchPipeline, { strict: false }).runWithSources = vi.fn().mockImplementation(search);
  const library = await seedLibrary(world.db, { rootPath: join(root, 'library'), mode: 'book_per_folder', name: 'Family' });

  const inDrop = (path: string) => join(drop, path);
  const inLibrary = (path: string) => join(root, 'library', path);

  /** An audio file with these tags. [pitch] makes it another recording. */
  const record = async (path: string, tags: Record<string, string>, pitch = 440, seconds = 2) => {
    await mkdir(dirname(path), { recursive: true });
    const said = Object.entries(tags).flatMap(([name, value]) => ['-metadata', `${name}=${value}`]);
    const codec = path.endsWith('.mp3') ? ['-c:a', 'libmp3lame'] : ['-c:a', 'aac', '-f', 'mp4'];
    await promisify(execFile)(FFMPEG, ['-v', 'error', '-f', 'lavfi', '-i', `sine=frequency=${pitch}:duration=${seconds}`, ...said, ...codec, path]);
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

  /** Hours that passed since the start of the test. */
  let hours = 0;
  const wait = () => void hours++;
  const sweep = () => service.sweep(Date.now() + LATER + hours * 3_600_000);

  const told = async (title: string) => (await world.db.select().from(drops)).filter((each) => each.title === title);
  const filesOf = async (bookId: number) =>
    (await world.db.select().from(bookFiles).where(eq(bookFiles.bookId, bookId))).map((file) => file.absolutePath).sort();

  /** Sweeps until that many more books were dealt with. */
  const settle = async (more: number) => {
    const before = (await world.db.select().from(drops)).length;
    await vi.waitFor(
      async () => {
        await sweep();
        expect(await world.db.select().from(drops)).toHaveLength(before + more);
      },
      { timeout: 40_000, interval: 200 },
    );
  };
  const close = async () => {
    await empty();
    await world.close();
    vi.unstubAllEnvs();
    await rm(root, { recursive: true, force: true });
  };

  return { ...world, service, root, drop, library, inDrop, inLibrary, record, shelve, wait, sweep, told, filesOf, settle, close };
}
