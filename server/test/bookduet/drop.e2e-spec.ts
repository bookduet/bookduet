import { existsSync } from 'node:fs';
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';
import { eq } from 'drizzle-orm';

import { bookDockFiles, bookMetadata, bookNarrators } from '../../src/db/schema';
import { loadLibraryBookState, seedLibrary, triggerAndWaitForLibraryScan } from '../e2e/app-harness';
import { createDropWorld, SAMPLES, type DropWorld } from './drop-world';

describe('The drop folder', () => {
  let world: DropWorld;

  beforeAll(async () => {
    world = await createDropWorld();
  }, 90_000);
  afterAll(() => world?.close());

  it('sorts a folder of unrelated audiobooks: to its book, on its own, or with a question', async () => {
    const worlds = await world.shelve('All These Worlds (Bobiverse Book 3)', 'Dennis Taylor');
    const river = await world.shelve("Heaven's River", 'Dennis E. Taylor');
    const tags = {
      album: 'All These Worlds: Bobiverse, Book 3',
      album_artist: 'Dennis E. Taylor',
      artist: 'Dennis E. Taylor',
      composer: 'Ray Porter',
    };
    await world.record(world.inDrop('fromKindle/AllTheseWorlds_ep6.m4b'), tags);
    await world.record(
      world.inDrop('fromKindle/HeavensRiver_ep7.m4b'),
      { album: "Heaven's River: Bobiverse, Book 4", artist: 'Dennis E. Taylor' },
      500,
    );
    await world.record(world.inDrop('fromKindle/Wraith_ep7.m4b'), { album: 'Wraith: The Convergence War, Book 1', artist: 'M.R. Forbes' }, 600);
    await world.settle(3);

    expect(await world.told('All These Worlds')).toMatchObject([{ how: 'joined', bookId: worlds.id, otherId: null }]);
    const audio = (await world.filesOf(worlds.id)).find((file) => file.endsWith('.m4b'));
    expect(dirname(audio!)).toBe(worlds.folder);
    expect(await readFile(join(worlds.folder, 'cover.jpg'), 'utf8')).toBe('the cover of the book');
    // What the book already said stays, and the recording adds who reads it.
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, worlds.id))).toMatchObject([
      { title: 'All These Worlds (Bobiverse Book 3)' },
    ]);
    expect(await world.db.select().from(bookNarrators).where(eq(bookNarrators.bookId, worlds.id))).toHaveLength(1);

    const [asked] = await world.told("Heaven's River");
    expect(asked).toMatchObject({ how: 'asked', otherId: river.id });
    expect(asked.bookId).not.toBe(river.id);
    expect(await world.filesOf(river.id)).toHaveLength(1);

    const [own] = await world.told('Wraith');
    expect(own).toMatchObject({ how: 'own', otherId: null });
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, own.bookId!))).toMatchObject([
      { title: 'Wraith', seriesName: 'The Convergence War', seriesIndex: '1', description: 'A starship is found.' },
    ]);
    expect(existsSync(world.inDrop('fromKindle'))).toBe(false);
  }, 60_000);

  it('leaves a second copy where it is, and says that the book has one', async () => {
    await world.record(world.inDrop('Again.m4b'), { album: 'All These Worlds: Bobiverse, Book 3', artist: 'Dennis E. Taylor' });
    await world.settle(1);
    expect((await world.told('All These Worlds')).map((each) => each.how).sort()).toEqual(['joined', 'there']);
    expect(existsSync(world.inDrop('Again.m4b'))).toBe(true);
    const rows = await world.db
      .select()
      .from(bookDockFiles)
      .where(eq(bookDockFiles.absolutePath, world.inDrop('Again.m4b')));
    expect(rows).toMatchObject([{ holdReason: 'duplicate', autoFinalizeSuppressed: true }]);
    await world.sweep();
    expect(await world.told('All These Worlds')).toHaveLength(2);
  }, 60_000);

  it('does not touch what is still being copied', async () => {
    await world.record(world.inDrop('Slow/01.mp3'), { album: 'Slow', artist: 'Somebody Else' });
    await world.service.sweep(Date.now());
    await world.service.sweep(Date.now() + 30_000);
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, world.inDrop('Slow/01.mp3'))),
    ).toEqual([]);
    await world.settle(1);
    expect(await world.told('Slow')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('brings a folder of chapters on several discs to its book, and deletes no cover', async () => {
    const house = await world.shelve('Холодный дом', 'Чарльз Диккенс');
    for (const [disc, name] of [
      ['CD 1', '01.mp3'],
      ['CD 1', '02.mp3'],
      ['CD 2', '01.mp3'],
    ]) {
      await world.record(world.inDrop(`Диккенс/${disc}/${name}`), {
        album: 'Холодный дом',
        artist: 'Чарльз Диккенс',
        title: `Глава ${disc} ${name}`,
      });
    }
    await writeFile(world.inDrop('Диккенс/cover.jpg'), 'another cover');
    await world.settle(1);
    expect(await world.told('Холодный дом')).toMatchObject([{ how: 'joined', bookId: house.id }]);
    const tracks = (await world.filesOf(house.id)).filter((file) => file.endsWith('.mp3'));
    expect(tracks.map((file) => file.slice(house.folder.length + 1))).toEqual(['CD 1/01.mp3', 'CD 1/02.mp3', 'CD 2/01.mp3']);
    expect(await readFile(world.inDrop('Диккенс/cover.jpg'), 'utf8')).toBe('another cover');
    expect(await readFile(join(house.folder, 'cover.jpg'), 'utf8')).toBe('the cover of the book');
  }, 60_000);

  it('makes one book of a text and a recording that come together', async () => {
    await mkdir(world.inDrop('Both'));
    await copyFile(join(SAMPLES, 'town.epub'), world.inDrop('Both/town.epub'));
    const { MetadataExtractionService } = await import('../../src/modules/metadata/metadata-extraction.service');
    const { metadata } = await world.app
      .get(MetadataExtractionService, { strict: false })
      .extractWithCoverFallback(world.inDrop('Both/town.epub'), 'epub');
    await world.record(world.inDrop('Both/town.m4b'), { album: metadata!.title!, artist: metadata!.authors[0].name });
    await world.settle(2);
    const [text, audio] = await world.told(metadata!.title!);
    expect([text.how, audio.how]).toEqual(['own', 'joined']);
    expect(audio.bookId).toBe(text.bookId);
    // What a site found is another book, so nothing of it is taken.
    expect(await world.db.select().from(bookMetadata).where(eq(bookMetadata.bookId, text.bookId!))).toMatchObject([
      { title: metadata!.title, description: null },
    ]);
    expect((await world.filesOf(text.bookId!)).map((file) => file.split('.').pop())).toEqual(['epub', 'm4b']);
  }, 60_000);

  it('takes an MP4 for an M4B, and says of an encrypted one that nothing can play it', async () => {
    await world.record(world.inDrop('Plain.mp4'), { album: 'Plain', artist: 'Somebody Else' });
    await world.settle(1);
    const [plain] = await world.told('Plain');
    expect((await world.filesOf(plain.bookId!)).map((file) => basename(file).split('.').pop())).toEqual(['m4b']);

    await world.record(join(world.root, 'open.mp4'), { album: 'Legion', artist: 'Dennis E. Taylor' });
    const bytes = await readFile(join(world.root, 'open.mp4'));
    bytes.write('aavd', bytes.indexOf('mp4a'), 'latin1');
    await writeFile(world.inDrop('Legion.mp4'), bytes);
    await writeFile(world.inDrop('Torn.m4b'), bytes.subarray(0, 200));
    await world.settle(2);
    expect(await world.told('Legion.mp4')).toMatchObject([{ how: 'locked', bookId: null }]);
    expect(await world.told('Torn.m4b')).toMatchObject([{ how: 'broken', bookId: null }]);
    expect([existsSync(world.inDrop('Legion.mp4')), existsSync(world.inDrop('Torn.m4b'))]).toEqual([true, true]);
  }, 60_000);

  it('leaves the library as a scan would make it', async () => {
    const state = async () =>
      // The covers put there by hand are new to the scan.
      (await loadLibraryBookState(world.db, world.library.libraryId)).map((book) => ({
        ...book,
        filePaths: book.filePaths.filter((path) => !path.endsWith('cover.jpg')),
      }));
    const before = await state();
    await triggerAndWaitForLibraryScan(world, world.library.libraryId);
    expect(await state()).toEqual(before);
  }, 60_000);

  it('waits while the library is read-only', async () => {
    const { libraries } = await import('../../src/db/schema');
    await world.db.update(libraries).set({ readOnly: true }).where(eq(libraries.id, world.library.libraryId));
    await world.record(world.inDrop('Later.m4b'), { album: 'Later', artist: 'Somebody Else' });
    await world.sweep();
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, world.inDrop('Later.m4b'))),
    ).toEqual([]);
    await world.db.update(libraries).set({ readOnly: false }).where(eq(libraries.id, world.library.libraryId));
    await world.settle(1);
    expect(await world.told('Later')).toMatchObject([{ how: 'own' }]);
  }, 60_000);

  it('takes nothing while a library is in the drop folder', async () => {
    const { libraryFolders } = await import('../../src/db/schema');
    const { libraryId } = await seedLibrary(world.db, { rootPath: world.inDrop('Inside'), mode: 'book_per_file', name: 'Inside' });
    await world.record(world.inDrop('Mine.m4b'), { album: 'Mine', artist: 'Somebody Else' });
    await world.sweep();
    expect(await world.told('Mine')).toEqual([]);
    expect(
      await world.db
        .select()
        .from(bookDockFiles)
        .where(eq(bookDockFiles.absolutePath, world.inDrop('Mine.m4b'))),
    ).toEqual([]);
    await world.db.delete(libraryFolders).where(eq(libraryFolders.libraryId, libraryId));
    await world.settle(1);
    expect(await world.told('Mine')).toMatchObject([{ how: 'own' }]);
  }, 60_000);
});
