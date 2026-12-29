import './tools';

import { existsSync } from 'node:fs';
import { chmod, mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { eq } from 'drizzle-orm';
import { vi } from 'vitest';
import type { Drops } from '@bookorbit/types';

import { drops } from '../../src/bookduet/db/schema';
import { authors, bookAuthors, bookDockFiles, bookMetadata, libraries } from '../../src/db/schema';
import { AppSettingsService } from '../../src/modules/app-settings/app-settings.service';
import { BookDockFinalizeService } from '../../src/modules/book-dock/book-dock-finalize.service';
import { createDropWorld, type DropWorld } from './drop-world';

describe('The drop folder, and what the owner can put right', () => {
  let world: DropWorld;

  const state = async () => (await world.ask('GET', 'drops')).body as Drops;
  const until = (so: () => Promise<void> | void) =>
    vi.waitFor(
      async () => {
        world.wait();
        await world.sweep();
        await so();
      },
      { timeout: 20_000, interval: 200 },
    );
  const library = (values: Partial<typeof libraries.$inferInsert>) =>
    world.db.update(libraries).set(values).where(eq(libraries.id, world.library.libraryId));

  beforeAll(async () => {
    world = await createDropWorld();
  }, 90_000);
  afterAll(() => world?.close());

  it('has the folder before there is a library for the books', async () => {
    await rm(world.drop, { recursive: true });
    await library({ readOnly: true });
    await world.sweep();
    expect(existsSync(world.drop)).toBe(true);
    await library({ readOnly: false });
  });

  it('lists a second copy as long as it is in the folder', async () => {
    await world.shelve('Copied', 'Some Author');
    await world.record(world.inDrop('one.m4b'), { album: 'Copied', artist: 'Some Author' });
    await until(async () => expect(await world.told('Copied')).toHaveLength(1));
    await world.record(world.inDrop('two.m4b'), { album: 'Copied', artist: 'Some Author' }, 700);
    await until(async () => expect((await state()).problems).toMatchObject([{ title: 'Copied', how: 'there' }]));
    expect((await state()).recent).toMatchObject([{ title: 'Copied', how: 'joined' }]);
    await rm(world.inDrop('two.m4b'));
    expect((await state()).problems).toEqual([]);
  }, 60_000);

  it('lists a locked file before any number of second copies, and once when another takes its place', async () => {
    const report = (n: number, how: 'locked' | 'there', name: string) => ({ mark: `${n} 1 ${world.inDrop(name)}`, title: name, author: '', how });
    await writeFile(world.inDrop('Copy.m4b.x'), '');
    await writeFile(world.inDrop('Bought.x'), '');
    const copies = Array.from({ length: 250 }, (_, n) => `Copies/${n}.x`);
    await mkdir(world.inDrop('Copies'));
    for (const name of copies) await writeFile(world.inDrop(name), '');
    await world.db.insert(drops).values([report(1, 'locked', 'Copy.m4b.x'), report(2, 'locked', 'Bought.x'), report(3, 'locked', 'Gone.x')]);
    // Whatever is gone hides nothing that is there, and is remembered: the disk it is on may only be away.
    const gone = Array.from({ length: 4_200 }, (_, n) => report(n, n % 2 ? 'locked' : 'there', `Gone/${n}.x`));
    await world.db.insert(drops).values(gone);
    await world.db.insert(drops).values([report(4, 'there', 'Copy.m4b.x'), ...copies.map((name, n) => report(n, 'there', name))]);
    const { problems } = await state();
    expect(problems).toHaveLength(200);
    expect(problems[0]).toMatchObject({ title: 'Bought.x', how: 'locked' });
    expect(problems.filter(({ how }) => how === 'locked')).toHaveLength(1);
    expect(problems.filter(({ how }) => how === 'there')).toHaveLength(199);
    expect(await world.told('Gone.x')).toHaveLength(1);
    expect(await world.told('Gone/7.x')).toHaveLength(1);
    for (const name of ['Copies', 'Copy.m4b.x', 'Bought.x']) await rm(world.inDrop(name), { recursive: true });
  }, 60_000);

  it('takes nothing it could only copy, and says so', async () => {
    for (let n = 1; n <= 3; n++) await world.record(world.inDrop(`Rooted/0${n}.mp3`), { album: 'Rooted' });
    await chmod(world.inDrop('Rooted'), 0o555);
    await until(async () => expect((await state()).problems).toHaveLength(3));
    expect((await state()).problems[0]).toMatchObject({ how: 'failed', why: 'unreadable' });
    await chmod(world.inDrop('Rooted'), 0o755);
    await until(async () => expect(await world.told('Rooted')).toMatchObject([{ how: 'own' }]));
    expect((await state()).problems).toEqual([]);
  }, 60_000);

  it('makes no new books of files that BookOrbit copied but could not take away', async () => {
    for (let n = 1; n <= 3; n++) await world.record(world.inDrop(`Sticky/0${n}.mp3`), { album: 'Sticky' });
    const finalizer = world.app.get(BookDockFinalizeService, { strict: false });
    const finalize = finalizer.finalizeManagedFile.bind(finalizer);
    const spy = vi.spyOn(finalizer, 'finalizeManagedFile').mockImplementationOnce((async (...given: Parameters<typeof finalize>) => {
      const done = await finalize(...given);
      for (let n = 1; n <= 3; n++) await world.record(world.inDrop(`Sticky/0${n}.mp3`), { album: 'Sticky' });
      return done;
    }) as never);
    await until(() => expect(spy).toHaveBeenCalled());
    spy.mockRestore();
    for (let n = 0; n < 3; n++) {
      world.wait();
      await world.sweep();
    }
    expect((await world.told('Sticky')).map((each) => each.how)).toEqual(['own', 'there', 'there', 'there']);
    await rm(world.inDrop('Sticky'), { recursive: true });
  }, 60_000);

  it('says that the library takes no such files', async () => {
    await library({ allowedFormats: ['epub'] });
    await world.record(world.inDrop('Unwanted.m4b'), { album: 'Unwanted', artist: 'Some Author' });
    await until(async () => expect((await state()).problems).toMatchObject([{ how: 'failed', why: 'format' }]));
    await library({ allowedFormats: [] });
    await until(async () => expect(await world.told('Unwanted')).toMatchObject([{ how: 'own', why: null }]));
  }, 60_000);

  it('says that the dock is paused', async () => {
    const settings = world.app.get(AppSettingsService, { strict: false });
    const spy = vi.spyOn(settings, 'isBookDockPaused').mockResolvedValue(true);
    expect(await state()).toMatchObject({ problem: 'paused' });
    spy.mockRestore();
    expect(await state()).toMatchObject({ problem: null });
  });

  it('is not stopped by a cover that lies in the folder of the book', async () => {
    await mkdir(world.inLibrary('Some Author/Coverless'), { recursive: true });
    await writeFile(world.inLibrary('Some Author/Coverless/cover.jpg'), 'left behind');
    await world.record(world.inDrop('Coverless/a.m4b'), { album: 'Coverless', artist: 'Some Author' });
    await writeFile(world.inDrop('Coverless/cover.jpg'), 'another');
    await until(async () => expect(await world.told('Coverless')).toMatchObject([{ how: 'own' }]));
    expect(existsSync(world.inDrop('Coverless/cover.jpg'))).toBe(true);
  }, 60_000);

  it('reads the names in old Russian tags', async () => {
    await world.record(world.inDrop('plain.mp3'), {});
    const tag = Buffer.alloc(128);
    tag.write('TAG');
    Buffer.from([0xd1, 0xea, 0xe0, 0xe7, 0xea, 0xe0]).copy(tag, 33); // Its artist is "Сказка", in windows-1251.
    const sound = await readFile(world.inDrop('plain.mp3'));
    // Without the newer kind of tags that stands before the sound.
    const newer = 10 + sound.subarray(6, 10).reduce((size, byte) => size * 128 + byte, 0);
    await writeFile(world.inDrop('Курочка.mp3'), Buffer.concat([sound.subarray(newer), tag]));
    await rm(world.inDrop('plain.mp3'));
    await until(async () => expect(await world.told('Курочка')).toHaveLength(1));
    const [{ bookId }] = await world.told('Курочка');
    const by = world.db.select({ name: authors.name }).from(authors).innerJoin(bookAuthors, eq(bookAuthors.authorId, authors.id));
    expect(await by.where(eq(bookAuthors.bookId, bookId!))).toEqual([{ name: 'Сказка' }]);
    expect((await world.filesOf(bookId!))[0]).toContain('/Сказка/');
  }, 60_000);

  it('still knows its second copies when the folder was away for a while', async () => {
    await world.record(world.inDrop('one.m4b'), { album: 'Kept in Mind', artist: 'Some Author' });
    await until(async () => expect(await world.told('Kept in Mind')).toHaveLength(1));
    await world.record(world.inDrop('two.m4b'), { album: 'Kept in Mind', artist: 'Some Author' });
    await until(async () => expect((await state()).problems).toMatchObject([{ title: 'Kept in Mind', how: 'there' }]));
    const [{ bookId }] = await world.told('Kept in Mind');
    await world.db.update(bookMetadata).set({ title: 'Put Right' }).where(eq(bookMetadata.bookId, bookId!));

    const [folder, away] = [world.drop, `${world.drop}-away`];
    await rename(folder, away);
    expect((await state()).problems).toEqual([]);
    for (let n = 0; n < 2; n++) {
      world.wait();
      await world.sweep();
    }
    await rm(folder, { recursive: true, force: true });
    await rename(away, folder);
    for (let n = 0; n < 2; n++) {
      world.wait();
      await world.sweep();
    }
    expect((await world.told('Kept in Mind')).map(({ how }) => how).sort()).toEqual(['own', 'there']);
    expect((await state()).problems).toHaveLength(1);
    await rm(world.inDrop('two.m4b'));
  }, 60_000);

  it('forgets what somebody threw away on the page of BookOrbit', async () => {
    await world.record(world.inDrop('Thrown.m4b'), { album: 'Thrown', artist: 'Some Author' });
    const spy = vi
      .spyOn(world.app.get(BookDockFinalizeService, { strict: false }), 'finalizeManagedFile')
      .mockResolvedValue({ success: false } as never);
    await until(async () => expect((await state()).problems).toMatchObject([{ title: 'Thrown', how: 'failed' }]));
    spy.mockRestore();
    await rm(world.inDrop('Thrown.m4b'));
    await world.db.delete(bookDockFiles).where(eq(bookDockFiles.absolutePath, world.inDrop('Thrown.m4b')));
    expect((await state()).problems).toEqual([]);
  }, 60_000);
});
