import './tools';

import { existsSync } from 'node:fs';
import { chmod, copyFile, mkdir, readdir, rename, rm, utimes, writeFile } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';
import { eq, like } from 'drizzle-orm';
import { vi } from 'vitest';
import type { Drops } from '@bookorbit/types';

import { dropMoves, drops } from '../../src/bookduet/db/schema';
import { DropRepository, type Move } from '../../src/bookduet/drop/drop.repository';
import { bookDockFiles, bookMetadata, books, scanJobs } from '../../src/db/schema';
import { BookDockFinalizeService } from '../../src/modules/book-dock/book-dock-finalize.service';
import { triggerAndWaitForLibraryScan } from '../e2e/app-harness';
import { createDropWorld, SAMPLES, type DropWorld } from './drop-world';

describe('The drop folder, when it has to try again', () => {
  let world: DropWorld;

  const finalizer = () => world.app.get(BookDockFinalizeService, { strict: false });
  const scan = () => triggerAndWaitForLibraryScan(world, world.library.libraryId);
  const chapters = async (folder: string, tags: Record<string, string>, count = 4) => {
    for (let n = 1; n <= count; n++) await world.record(world.inDrop(`${folder}/0${n}.mp3`), { ...tags, title: `Chapter ${n}` });
  };
  /** Sweeps, hours apart, until that is so. */
  const until = (so: () => Promise<void> | void) =>
    vi.waitFor(
      async () => {
        world.wait();
        await world.sweep();
        await so();
      },
      { timeout: 20_000, interval: 200 },
    );
  /** The server stops as this many files have arrived. */
  const stopAfter = async (title: string, count: number, then: () => Promise<unknown>, how = 'own') => {
    const stop = vi.spyOn(finalizer(), 'finalizeManagedFile').mockImplementationOnce((async () => {
      const [{ files }] = await world.db.select().from(dropMoves);
      for (const { from, to } of files.slice(0, count)) {
        await mkdir(dirname(to), { recursive: true });
        await rename(from, to);
      }
      await then();
      throw new Error('stopped');
    }) as never);
    await until(() => expect(stop).toHaveBeenCalled());
    stop.mockRestore();
    await until(async () => expect((await world.told(title)).map((each) => each.how)).toEqual([how]));
    return (await world.told(title))[0].bookId!;
  };
  beforeAll(async () => {
    world = await createDropWorld();
  }, 90_000);
  afterAll(() => world?.close());

  it('files a book of its own whole, although a scan made a book of its first half', async () => {
    await chapters('Alone Here', { album: 'Alone Here', artist: 'Some Author' });
    const id = await stopAfter('Alone Here', 2, scan);
    const files = await world.filesOf(id);
    expect(files.map((file) => basename(file))).toEqual(['01.mp3', '02.mp3', '03.mp3', '04.mp3']);
    expect(files.every((file) => existsSync(file))).toBe(true);
    expect(basename(dirname(files[0]))).toBe('Alone Here');
    const known = await world.db.select({ title: bookMetadata.title }).from(bookMetadata);
    expect(known.filter(({ title }) => title?.startsWith('Alone Here'))).toEqual([{ title: 'Alone Here' }]);
  }, 60_000);

  it('leaves no half of a copy in the library, but those that are being written', async () => {
    await chapters('Halved', { album: 'Halved', artist: 'Some Author' });
    const [half, other] = [1, 2].map((n) => `.bookorbit-upload-0000000${n}-0000-4000-8000-000000000000.tmp`);
    const id = await stopAfter('Halved', 2, async () => {
      const [{ files }] = await world.db.select().from(dropMoves);
      for (const name of [half, other]) await writeFile(join(dirname(files[0].to), name), 'half');
      await utimes(join(dirname(files[0].to), half), new Date(0), new Date(0));
    });
    const files = await world.filesOf(id);
    expect((await readdir(dirname(files[0]))).sort()).toEqual([other, '01.mp3', '02.mp3', '03.mp3', '04.mp3']);
  }, 60_000);

  it('gives a book its title when it was stopped just before that', async () => {
    await chapters('Nameless', { album: 'Nameless', artist: 'Some Author' }, 2);
    const id = await stopAfter('Nameless', 2, async () => {
      await scan();
      const [{ files }] = await world.db.select().from(dropMoves);
      const [book] = await world.db
        .select()
        .from(books)
        .where(eq(books.folderPath, dirname(files[0].to)));
      await world.db.update(bookMetadata).set({ title: null }).where(eq(bookMetadata.bookId, book.id));
    });
    expect(await world.db.select({ title: bookMetadata.title }).from(bookMetadata).where(eq(bookMetadata.bookId, id))).toEqual([
      { title: 'Nameless' },
    ]);
  }, 60_000);

  it('keeps the author and series it had worked out when it was stopped just before writing them', async () => {
    await world.record(world.inDrop('Jane Roe - x.m4b'), { album: 'Untold Things: Things, Book 2', artist: 'Jane Roe' });
    const id = await stopAfter('Untold Things', 1, async () => {
      await scan();
      const [{ files }] = await world.db.select().from(dropMoves);
      const [book] = await world.db
        .select()
        .from(books)
        .where(eq(books.folderPath, dirname(files[0].to)));
      await world.db.update(bookMetadata).set({ title: null }).where(eq(bookMetadata.bookId, book.id));
    });
    const [known] = await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, id));
    expect(known).toMatchObject({ title: 'Untold Things', seriesName: 'Things' });
  }, 60_000);

  it('knows its book after a second stop, while the files were coming back', async () => {
    const { id } = await world.shelve('Stopped Twice', 'Some Author');
    await chapters('Stopped Twice', { album: 'Stopped Twice', artist: 'Some Author' });
    const repository = world.app.get(DropRepository, { strict: false });
    const second = async () => {
      await scan();
      const moving = repository.moving.bind(repository);
      const spy = vi.spyOn(repository, 'moving').mockImplementationOnce((async (move: Move) => {
        await moving(move);
        for (const { from, to } of move.files.slice(0, 2)) await rename(to, from);
        spy.mockRestore();
        // And once it is up again, something else is in the way for a while.
        vi.spyOn(finalizer(), 'finalizeManagedFile').mockResolvedValueOnce({ success: false } as never);
        throw new Error('stopped again');
      }) as never);
    };
    expect(await stopAfter('Stopped Twice', 2, second, 'joined')).toBe(id);
    expect((await world.filesOf(id)).filter((file) => file.endsWith('.mp3'))).toHaveLength(4);
  }, 60_000);

  it('tries ever more seldom, and says so once', async () => {
    await world.record(world.inDrop('Never.m4b'), { album: 'Never', artist: 'Some Author' });
    const tries = vi.spyOn(finalizer(), 'finalizeManagedFile').mockImplementation((async () => {
      // As when BookOrbit takes back what it moved.
      await rename(world.inDrop('Never.m4b'), world.inDrop('Never.m4b.x'));
      await rename(world.inDrop('Never.m4b.x'), world.inDrop('Never.m4b'));
      return { success: false };
    }) as never);
    await until(() => expect(tries).toHaveBeenCalled());
    const start = Date.now() + 100 * 3_600_000;
    for (let minute = 0; minute < 20; minute++) await world.service.sweep(start + minute * 60_000);
    expect(tries.mock.calls.length).toBeLessThan(7);
    expect(await world.told('Never')).toMatchObject([{ how: 'failed', why: null }]);
    tries.mockRestore();
    await world.service.sweep(start + 5 * 3_600_000);
    expect(await world.told('Never')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('knows the folder beforehand, also when more is found online', async () => {
    await chapters('Ninth Wave', { album: 'Ninth Wave', artist: 'Ann First' }, 2);
    let foretold: string[] = [];
    const finalize = finalizer().finalizeManagedFile.bind(finalizer());
    const spy = vi.spyOn(finalizer(), 'finalizeManagedFile').mockImplementation((async (...given: Parameters<typeof finalize>) => {
      foretold = (await world.db.select().from(dropMoves))[0].files.map((file) => file.to);
      return finalize(...given);
    }) as never);
    await world.sweep();
    // The clock of these tests runs ahead, so nothing but this waits for the sites.
    await vi.waitFor(async () => {
      const [row] = await world.db.select().from(bookDockFiles).where(like(bookDockFiles.absolutePath, '%Ninth Wave%'));
      expect(row).toMatchObject({ status: 'ready', fetchedMetadata: { seriesName: 'Waves' } });
    }, 10_000);
    await until(async () => expect(await world.told('Ninth Wave')).toMatchObject([{ how: 'own' }]));
    spy.mockRestore();
    expect(await world.filesOf((await world.told('Ninth Wave'))[0].bookId!)).toEqual(foretold);
    expect(foretold[0]).toContain('/Waves/');
  }, 60_000);

  it('files what can be read when a file beside it cannot, and that one later', async () => {
    await copyFile(join(SAMPLES, 'town.epub'), world.inDrop('A.epub'));
    await chmod(world.inDrop('A.epub'), 0);
    await world.record(world.inDrop('Readable.m4b'), { album: 'Readable', artist: 'Somebody Else' });
    await until(async () => expect(await world.told('Readable')).toMatchObject([{ how: 'own' }]));
    expect(await world.told('A.epub')).toMatchObject([{ how: 'failed', why: 'unreadable' }]);
    expect(((await world.ask('GET', 'drops')).body as Drops).problems).toMatchObject([{ title: 'A.epub', why: 'unreadable' }]);
    await chmod(world.inDrop('A.epub'), 0o644);
    await until(() => expect(existsSync(world.inDrop('A.epub'))).toBe(false));
    expect(await world.told('A.epub')).toEqual([]);
  }, 60_000);

  it('does not file a recording without the chapter that cannot be read', async () => {
    await chapters('Whole Only', { album: 'Whole Only', artist: 'Some Author' }, 3);
    await chmod(world.inDrop('Whole Only/02.mp3'), 0);
    for (let n = 0; n < 3; n++) {
      world.wait();
      await world.sweep();
    }
    expect(await world.told('Whole Only')).toEqual([]);
    await chmod(world.inDrop('Whole Only/02.mp3'), 0o644);
    await until(async () => expect(await world.told('Whole Only')).toMatchObject([{ how: 'own' }]));
    expect(await world.filesOf((await world.told('Whole Only'))[0].bookId!)).toHaveLength(3);
  }, 60_000);

  it('waits for the other part when that is an MP4', async () => {
    const [one, two] = ['m4b', 'mp4'].map((format, n) => world.inDrop(`Mixed/Mixed - Part ${n + 1}.${format}`));
    await world.record(one, { album: 'Mixed', artist: 'Some Author' }, 300, 4);
    await world.record(two, { album: 'Mixed', artist: 'Some Author' }, 400, 8);
    await until(async () => expect(await world.told('Mixed')).toMatchObject([{ how: 'own' }]));
    expect(await world.filesOf((await world.told('Mixed'))[0].bookId!)).toHaveLength(2);
  }, 60_000);

  it.each(['Long Story/', ''])(
    'waits for a part that cannot be read, in %s',
    async (folder) => {
      const title = folder ? 'Long Story' : 'Longer Tale';
      const part = (n: number) => world.inDrop(`${folder}${title} - Part ${n}.m4b`);
      for (const n of [1, 2]) await world.record(part(n), { album: title, artist: 'Some Author' }, 300 + n, n * 4);
      await chmod(part(2), 0);
      for (let n = 0; n < 2; n++) {
        world.wait();
        await world.sweep();
      }
      expect(await world.told(title)).toEqual([]);
      await chmod(part(2), 0o644);
      await until(async () => expect(await world.told(title)).toMatchObject([{ how: 'own' }]));
      expect(await world.filesOf((await world.told(title))[0].bookId!)).toHaveLength(2);
    },
    60_000,
  );

  it('does without a cover that was taken out again', async () => {
    await world.record(world.inDrop('Covered/a.m4b'), { album: 'Covered', artist: 'Some Author' });
    await writeFile(world.inDrop('Covered/cover.jpg'), 'a picture');
    const stop = vi.spyOn(finalizer(), 'finalizeManagedFile').mockResolvedValue({ success: false } as never);
    await until(() => expect(stop).toHaveBeenCalled());
    stop.mockRestore();
    await rm(world.inDrop('Covered/cover.jpg'));
    await until(async () => expect(await world.told('Covered')).toMatchObject([{ how: 'own' }]));
  }, 60_000);

  it('waits while the library is being read', async () => {
    const [job] = await world.db
      .insert(scanJobs)
      .values({ libraryId: world.library.libraryId, triggeredBy: 'manual', status: 'running' })
      .returning();
    expect((await world.ask('GET', 'drops')).body).toMatchObject({ problem: 'reading', library: { name: 'Family' } });
    await world.db.delete(scanJobs).where(eq(scanJobs.id, job.id));
    expect((await world.ask('GET', 'drops')).body).toMatchObject({ problem: null });
  });

  it('asks no more when the book got another recording, and believes one answer at a time', async () => {
    const state = async () => (await world.ask('GET', 'drops')).body as Drops;
    const dune = await world.shelve('All These Worlds Forever', 'Dennis Taylor');
    await world.record(world.inDrop('read.m4b'), { album: 'All These Worlds Forever', artist: 'Ray Porter' });
    await until(async () => expect((await state()).waiting).toBe(1));
    await world.record(world.inDrop('sure.m4b'), { album: 'All These Worlds Forever', artist: 'Dennis Taylor' }, 700);
    await until(async () => expect((await world.told('All These Worlds Forever')).map((each) => each.how)).toEqual(['asked', 'joined']));
    expect(await world.filesOf(dune.id)).toHaveLength(2);
    expect(await state()).toMatchObject({ waiting: 0, questions: [] });

    await world.shelve('Two Answers At Once', 'Dennis Taylor');
    await world.record(world.inDrop('two.m4b'), { album: 'Two Answers At Once', artist: 'Ray Porter' }, 800);
    await until(async () => expect((await state()).waiting).toBe(1));
    const [{ id, dropped, other }] = (await state()).questions;
    const answers = await Promise.all([true, false].map((same) => world.ask('POST', `drops/questions/${id}`, { same })));
    expect(answers.map(({ status }) => status).sort()).toEqual([204, 409]);
    const isSame = answers[0].status === 204;
    const [row] = await world.db.select().from(drops).where(eq(drops.id, id));
    expect(row).toMatchObject({ how: isSame ? 'joined' : 'own' });
    expect((await state()).recent.find((each) => each.id === id)).toMatchObject({ how: row.how, bookId: isSame ? other.id : dropped.id });
  }, 60_000);
});
