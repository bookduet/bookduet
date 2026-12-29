import { FFMPEG } from './tools';

import { execFile } from 'node:child_process';
import { existsSync } from 'node:fs';
import { chmod, copyFile, mkdir, readFile, rename, rm, truncate, writeFile } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';
import { promisify } from 'node:util';
import { vi } from 'vitest';

import { dropMoves } from '../../src/bookduet/db/schema';
import { bookDockFiles } from '../../src/db/schema';
import { BookDockIngestService } from '../../src/modules/book-dock/book-dock-ingest.service';
import { BookDockFinalizeService } from '../../src/modules/book-dock/book-dock-finalize.service';
import { triggerAndWaitForLibraryScan } from '../e2e/app-harness';
import { createDropWorld, SAMPLES, type DropWorld } from './drop-world';

describe('The drop folder, when something is wrong', () => {
  let world: DropWorld;

  const docked = async (name: string) => (await world.db.select().from(bookDockFiles)).find((row) => row.absolutePath === world.inDrop(name));
  /** What happens instead of the next filing, just before the server is stopped. */
  const stopAfter = (act: (files: { from: string; to: string }[]) => Promise<unknown>) => {
    const finalize = world.app.get(BookDockFinalizeService, { strict: false });
    return vi.spyOn(finalize, 'finalizeManagedFile').mockImplementationOnce((async () => {
      const [{ files }] = await world.db.select().from(dropMoves);
      await act(files);
      throw new Error('stopped');
    }) as never);
  };
  const names = async (bookId: number) => (await world.filesOf(bookId)).map((file) => basename(file));
  const chapters = async (folder: string, tags: Record<string, string>, count = 4) => {
    for (let n = 1; n <= count; n++) await world.record(world.inDrop(`${folder}/0${n}.mp3`), { ...tags, title: `Chapter ${n}` });
  };

  beforeAll(async () => {
    world = await createDropWorld();
  }, 90_000);
  afterAll(() => world?.close());

  it('keeps texts that broke off or are locked out of the library', async () => {
    await writeFile(world.inDrop('Empty.epub'), '');
    for (const name of ['Page.pdf', 'Page.cbr']) await writeFile(world.inDrop(name), '<html>Not found</html>');
    for (const name of ['town.epub', 'alice.azw3', 'kashtanka.fb2']) {
      await copyFile(join(SAMPLES, name), world.inDrop(`Half ${name}`));
      await truncate(world.inDrop(`Half ${name}`), Math.floor((await readFile(join(SAMPLES, name))).length / 2));
    }
    await world.settle(6);
    for (const name of ['Empty.epub', 'Page.pdf', 'Page.cbr', 'Half town.epub', 'Half alice.azw3', 'Half kashtanka.fb2']) {
      expect(await world.told(name)).toMatchObject([{ how: 'broken', bookId: null }]);
      expect(existsSync(world.inDrop(name))).toBe(true);
    }
    const kindle = await readFile(join(SAMPLES, 'alice.azw3'));
    kindle.writeUInt16BE(2, kindle.readUInt32BE(78) + 12);
    await writeFile(world.inDrop('Bought.azw3'), kindle);
    await world.settle(1);
    expect(await world.told('Bought.azw3')).toMatchObject([{ how: 'locked' }]);
  }, 60_000);

  it('goes on when a text is taken out again before it was read', async () => {
    const queue = vi.spyOn(world.app.get(BookDockIngestService, { strict: false }), 'queuePlacedFile');
    queue.mockResolvedValueOnce(undefined as never);
    await copyFile(join(SAMPLES, 'town.epub'), world.inDrop('Gone.epub'));
    await world.sweep();
    expect(await docked('Gone.epub')).toMatchObject({ status: 'pending' });
    await rm(world.inDrop('Gone.epub'));
    queue.mockRestore();
    await world.record(world.inDrop('Waits.m4b'), { album: 'Waits', artist: 'Somebody Else' });
    await world.settle(1);
    expect(await world.told('Waits')).toMatchObject([{ how: 'own' }]);
    expect(await docked('Gone.epub')).toBeUndefined();
  }, 60_000);

  it('files the others when a folder cannot be read', async () => {
    await mkdir(world.inDrop('Shelf/Closed'), { recursive: true });
    await world.record(world.inDrop('Shelf/Fine.m4b'), { album: 'Fine', artist: 'Somebody Else' });
    await chmod(world.inDrop('Shelf/Closed'), 0);
    await world.settle(1);
    expect(await world.told('Fine')).toMatchObject([{ how: 'own' }]);
    await chmod(world.inDrop('Shelf/Closed'), 0o755);
  }, 60_000);

  it('tries again when it was the fault of the disk', async () => {
    const { folder } = await world.shelve('Later On', 'Some Author');
    await chmod(folder, 0o555);
    await world.record(world.inDrop('Later On.m4b'), { album: 'Later On', artist: 'Some Author' });
    await world.settle(1);
    expect(await world.told('Later On')).toMatchObject([{ how: 'failed' }]);
    expect(existsSync(world.inDrop('Later On.m4b'))).toBe(true);
    await chmod(folder, 0o755);
    world.wait();
    await world.sweep();
    expect(await world.told('Later On')).toMatchObject([{ how: 'joined', why: null }]);
  }, 60_000);

  it.each([false, true])(
    'files a recording whole after a stop in the middle, a scan in between: %s',
    async (isScanned) => {
      const title = isScanned ? 'Bleak House' : 'Hard Times';
      const { id, folder } = await world.shelve(title, 'Charles Dickens');
      await chapters(title, { album: title, artist: 'Charles Dickens' });
      const stop = stopAfter(async (files) => {
        for (const { from, to } of files.slice(0, 2)) await rename(from, to);
      });
      await vi.waitFor(
        async () => {
          await world.sweep();
          expect(existsSync(join(folder, '02.mp3'))).toBe(true);
        },
        { timeout: 20_000, interval: 200 },
      );
      stop.mockRestore();
      if (isScanned) {
        await triggerAndWaitForLibraryScan(world, world.library.libraryId);
        expect(await names(id)).toContain('02.mp3');
      }
      world.wait();
      await vi.waitFor(
        async () => {
          await world.sweep();
          world.wait();
          expect((await world.told(title)).map((each) => each.how)).toContain('joined');
        },
        { timeout: 20_000, interval: 200 },
      );
      expect((await names(id)).filter((name) => name.endsWith('.mp3'))).toEqual(['01.mp3', '02.mp3', '03.mp3', '04.mp3']);
      expect(existsSync(world.inDrop(title))).toBe(false);
      expect(await world.db.select().from(dropMoves)).toEqual([]);
    },
    60_000,
  );

  it('only says so when it was stopped after the last file', async () => {
    const { id } = await world.shelve('Little Dorrit', 'Charles Dickens');
    await chapters('Little Dorrit', { album: 'Little Dorrit', artist: 'Charles Dickens' }, 2);
    const stop = stopAfter(async (files) => {
      for (const { from, to } of files) await rename(from, to);
      await triggerAndWaitForLibraryScan(world, world.library.libraryId);
    });
    await world.settle(1);
    stop.mockRestore();
    world.wait();
    await world.sweep();
    expect((await world.told('Little Dorrit')).at(-1)).toMatchObject({ how: 'joined', bookId: id });
    expect((await names(id)).filter((name) => name.endsWith('.mp3'))).toEqual(['01.mp3', '02.mp3']);
  }, 60_000);

  it('takes another book with the name of one that was left there', async () => {
    await world.shelve('Twice', 'Some Author', 'fb2');
    await world.record(world.inDrop('one.m4b'), { album: 'Twice', artist: 'Some Author' });
    await world.settle(1);
    await world.record(world.inDrop('Book.m4b'), { album: 'Twice', artist: 'Some Author' });
    await world.settle(1);
    expect((await world.told('Twice')).map((each) => each.how)).toEqual(['joined', 'there']);
    await rm(world.inDrop('Book.m4b'));
    await world.record(world.inDrop('Book.m4b'), { album: 'Quite Another', artist: 'Somebody Else' }, 700);
    await world.settle(1);
    expect(await world.told('Quite Another')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('keeps books of the same name apart when nobody knows who wrote them', async () => {
    await chapters('Tales A', { album: 'Tales' }, 2);
    await world.settle(1);
    await chapters('Tales B', { album: 'Tales', artist: 'Quite Another' }, 3);
    await world.settle(1);
    const [first, second] = await world.told('Tales');
    expect(second.bookId).not.toBe(first.bookId);
    expect(await names(first.bookId!)).toHaveLength(2);
    expect(await names(second.bookId!)).toHaveLength(3);
    const [folder, other] = [await world.filesOf(first.bookId!), await world.filesOf(second.bookId!)].map(([file]) => dirname(file));
    expect(folder).not.toBe(other);
  }, 60_000);

  it('files a copy after all when its owner wants to keep both', async () => {
    await world.shelve('Both Of Them', 'Some Author');
    await world.record(world.inDrop('a.m4b'), { album: 'Both Of Them', artist: 'Some Author' });
    await world.settle(1);
    await world.record(world.inDrop('b.m4b'), { album: 'Both Of Them', artist: 'Some Author' }, 700);
    await world.settle(1);
    const { BookDockService } = await import('../../src/modules/book-dock/book-dock.service');
    await world.app.get(BookDockService, { strict: false }).keepBoth((await docked('b.m4b'))!.id, 1, true);
    await world.sweep();
    expect((await world.told('Both Of Them')).map((each) => each.how)).toEqual(['joined', 'own']);
  }, 60_000);

  it('does not take the old files of Audible for anything else, and takes M4Bs with pictures', async () => {
    const [album, pictures] = [join(world.root, 'plain.m4b'), world.inDrop('Pictures.m4b')];
    await world.record(album, { album: 'Pictures', artist: 'Somebody Else' });
    const film = ['-f', 'lavfi', '-i', 'color=red:size=64x64:duration=2:rate=1', '-map', '0:a', '-map', '1:v', '-c:a', 'copy', '-c:v', 'mjpeg'];
    await promisify(execFile)(FFMPEG, ['-v', 'error', '-i', album, ...film, '-f', 'mp4', pictures]);
    await world.settle(1);
    expect(await world.told('Pictures')).toMatchObject([{ how: 'own' }]);
    await writeFile(world.inDrop('Old.aa'), Buffer.from('0000000057907536', 'hex'));
    await world.settle(1);
    expect(await world.told('Old.aa')).toMatchObject([{ how: 'locked' }]);
    expect(existsSync(world.inDrop('Old.m4b'))).toBe(false);
  }, 60_000);
});
