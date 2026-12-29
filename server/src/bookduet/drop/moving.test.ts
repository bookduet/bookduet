import { chmod, mkdir, mkdtemp, readdir, readFile, rm, utimes, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { UploadDestinationExistsError, UploadStorageService } from '../../modules/upload/upload-storage.service';
import { reasonOf } from './fault';
import { isThere, moveTo, mustBeMovable, withoutHalves } from './moving';

describe('Moving what was dropped', () => {
  const storage = new UploadStorageService({} as never);
  let root: string;
  const at = (path: string) => join(root, path);

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'bookduet-moving-'));
    await writeFile(at('a.m4b'), 'sound');
  });
  afterEach(async () => {
    await chmod(at('fixed'), 0o755).catch(() => {});
    await rm(root, { recursive: true, force: true });
  });

  it('moves a file to a folder that is not there yet', async () => {
    await moveTo(storage, at('a.m4b'), at('Dune/a.m4b'));
    expect(await readdir(root)).toEqual(['Dune']);
    expect(await readFile(at('Dune/a.m4b'), 'utf8')).toBe('sound');
  });

  it('never moves one over another', async () => {
    await writeFile(at('b.m4b'), 'other');
    await expect(moveTo(storage, at('a.m4b'), at('b.m4b'))).rejects.toThrow(UploadDestinationExistsError);
    expect([await readFile(at('a.m4b'), 'utf8'), await readFile(at('b.m4b'), 'utf8')]).toEqual(['sound', 'other']);
  });

  it('knows whether a file is there, and whole', async () => {
    await mkdir(at('folder'));
    const asked: [string, number | null][] = [
      ['a.m4b', null],
      ['a.m4b', 5],
      ['a.m4b', 6],
      ['folder', null],
      ['none.m4b', null],
      ['a.m4b/inside', null],
    ];
    expect(await Promise.all(asked.map(([path, size]) => isThere(at(path), size)))).toEqual([true, true, false, false, false, false]);
  });

  it('fails when nobody can tell whether a file is there', async () => {
    await expect(isThere(at('x'.repeat(300)), null)).rejects.toMatchObject({ code: 'ENAMETOOLONG' });
  });

  it('takes away half copies from before it started, and nothing else', async () => {
    const half = (digit: string) => `.bookorbit-upload-${digit.repeat(8)}-1111-1111-1111-111111111111.tmp`;
    for (const name of [half('a'), half('b'), '.bookorbit-upload-mine.tmp']) await writeFile(at(name), 'half');
    const yesterday = new Date(Date.now() - 86_400_000);
    for (const name of [half('a'), '.bookorbit-upload-mine.tmp', 'a.m4b']) await utimes(at(name), yesterday, yesterday);
    await withoutHalves([root, at('none')]);
    expect((await readdir(root)).sort()).toEqual([half('b'), '.bookorbit-upload-mine.tmp', 'a.m4b'].sort());
  });

  // Whoever is root may do everything.
  it.skipIf(process.getuid?.() === 0)('says which files it may not read or move', async () => {
    await mkdir(at('fixed'));
    await writeFile(at('fixed/b.m4b'), 'sound');
    await chmod(at('fixed'), 0o555);
    await writeFile(at('secret.m4b'), 'sound', { mode: 0o000 });
    const why = (path: string) => mustBeMovable(at(path)).then(() => 'fine', reasonOf);
    expect(await Promise.all(['a.m4b', 'fixed/b.m4b', 'secret.m4b', 'none.m4b'].map(why))).toEqual(['fine', 'unreadable', 'unreadable', null]);
  });
});
