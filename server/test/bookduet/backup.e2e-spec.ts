import { randomBytes } from 'node:crypto';
import { TextReader, Uint8ArrayWriter, ZipWriter } from '@zip.js/zip.js';
import { sql } from 'drizzle-orm';

import { BackupService, MOST_BYTES } from '../../src/bookduet/backup/backup.service';
import { copies } from '../../src/bookduet/db/schema';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

/** A copy with this much in it, written at once as the app does. */
async function zip(...parts: string[]): Promise<Buffer> {
  const writer = new ZipWriter(new Uint8ArrayWriter(), { useWebWorkers: false });
  for (const [at, part] of parts.entries()) await writer.add(`${at}.json`, new TextReader(part), { dataDescriptor: true });
  return Buffer.from(await writer.close());
}

describe('The copy on the server', () => {
  let world: World;

  const put = async (at: number, body: Buffer | string, token?: string, replacing = false) =>
    (await world.ask('PUT', 'backup', { at, replacing, body: typeof body === 'string' ? body : body.toString('base64') }, token)).status;
  const get = async (token?: string) => {
    const { status, body } = await world.ask('GET', 'backup', undefined, token);
    if (status !== 200) return status;
    const { at, body: file } = body as { at: number; body: string };
    return { at, file: Buffer.from(file, 'base64') };
  };
  const age = (days: number) => world.db.execute(sql`update ${copies} set kept_at = kept_at - make_interval(days => ${days})`);

  beforeAll(async () => {
    world = await createWorld();
  }, 60_000);

  afterEach(() => world.db.delete(copies));
  afterAll(() => world?.close());

  it('gives back what the sample sends', async () => {
    expect(await get()).toBe(404);
    expect(wrongIn(sample('backup'), 'Backup')).toEqual([]);
    expect(wrongIn(sample('backup.request'), 'BackupSent')).toEqual([]);
    expect(await world.ask('PUT', 'backup', sample('backup.request'))).toEqual({ status: 204, body: null });
    expect(await world.ask('GET', 'backup')).toEqual({ status: 200, body: sample('backup') });
  });

  it('needs a login, and is for its own reader only', async () => {
    expect((await world.ask('GET', 'backup', undefined, '')).status).toBe(401);
    expect((await world.ask('PUT', 'backup', sample('backup.request'), '')).status).toBe(401);
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    const [mine, theirs] = [await zip('mine'), await zip('theirs')];
    expect(await put(1, mine)).toBe(204);
    expect(await get(accessToken)).toBe(404);
    expect(await put(2, theirs, accessToken)).toBe(204);
    expect(await get()).toEqual({ at: 1, file: mine });
    expect(await get(accessToken)).toEqual({ at: 2, file: theirs });

    await world.db.execute(sql`delete from public.users where id = ${userId}`);
    await world.app.get(BackupService, { strict: false }).everyDay();
    expect(await world.db.select({ at: copies.madeAt }).from(copies)).toEqual([{ at: 1 }]);
  });

  it('refuses what is no whole copy, and keeps the one it has', async () => {
    const good = await zip('a'.repeat(5000), 'b');
    await put(1, good);
    const wrong = [
      good.subarray(0, good.length - 30),
      good.subarray(100),
      Buffer.from('no zip'),
      Buffer.alloc(0),
      '{}',
      `${good.toString('base64')}*`,
    ];
    for (const body of wrong) expect(await put(2, body)).toBe(400);
    expect((await world.ask('PUT', 'backup', { at: 'now', replacing: false, body: good.toString('base64') })).status).toBe(400);
    expect((await world.ask('PUT', 'backup', { at: 2, replacing: 'yes', body: good.toString('base64') })).status).toBe(400);
    expect(await get()).toEqual({ at: 1, file: good });
  });

  it('takes one of many megabytes, and no larger one than it should', async () => {
    const large = await zip(randomBytes(6_000_000).toString('base64'));
    expect(large.length).toBeGreaterThan(5_000_000);
    expect(await put(1, large)).toBe(204);
    expect(await get()).toEqual({ at: 1, file: large });
    expect(await put(2, 'a'.repeat(MOST_BYTES))).toBe(413);
  });

  it('gives the last one, and never lets an empty one destroy the last good one', async () => {
    const [good, better, empty] = [await zip('a'.repeat(10_000)), await zip('b'.repeat(9000)), await zip('[]')];
    await put(1, good);
    await put(2, better);
    expect(await get()).toEqual({ at: 2, file: better });
    // An app that lost everything sends an empty copy night after night.
    for (const at of [3, 4, 5, 6]) {
      await put(at, empty);
      expect(await get()).toEqual({ at: 2, file: better });
    }
    // It filled again.
    await put(7, good);
    expect(await get()).toEqual({ at: 7, file: good });
    await put(8, empty);
    expect(await get()).toEqual({ at: 7, file: good });
  });

  it('believes after three months that there is less now, and still keeps the older one', async () => {
    const [good, small] = [await zip('a'.repeat(10_000)), await zip('b'.repeat(1000))];
    await put(1, good);
    await put(2, small);
    await age(60);
    expect(await get()).toEqual({ at: 1, file: good });
    await age(40);
    await put(3, small);
    expect(await get()).toEqual({ at: 3, file: small });
    expect(await world.db.select({ at: copies.madeAt }).from(copies).orderBy(copies.madeAt)).toEqual([{ at: 1 }, { at: 3 }]);
  });

  it('gives what the reader let take the place of a fuller one, and what came after it', async () => {
    const [first, second, third] = [await zip('a'.repeat(10_000)), await zip('b'.repeat(3000)), await zip('[]')];
    await put(1, first);
    expect(await put(2, second, undefined, true)).toBe(204);
    expect(await get()).toEqual({ at: 2, file: second });
    // Night after night.
    for (const at of [3, 4]) {
      await put(at, second);
      expect(await get()).toEqual({ at, file: second });
    }
    // Another phone, that never asked.
    await put(5, third);
    expect(await get()).toEqual({ at: 4, file: second });
    // And once it did, on top of the thin one there.
    await put(6, third, undefined, true);
    expect(await get()).toEqual({ at: 6, file: third });
  });

  it('never lets an empty one destroy a smaller one that was believed', async () => {
    const [good, small, empty] = [await zip('a'.repeat(10_000)), await zip('b'.repeat(3000)), await zip('[]')];
    await put(1, good);
    await put(2, small);
    await age(100);
    await put(3, small);
    expect(await get()).toEqual({ at: 3, file: small });
    for (const at of [4, 5]) {
      await put(at, empty);
      expect(await get()).toEqual({ at: 3, file: small });
    }
  });

  it('does not believe an empty one at once because the good one is old', async () => {
    const [good, empty] = [await zip('a'.repeat(10_000)), await zip('[]')];
    await put(1, good);
    await age(100);
    await put(2, empty);
    expect(await get()).toEqual({ at: 1, file: good });
  });

  it('keeps two when several come at once', async () => {
    const files = await Promise.all([1, 2, 3, 4, 5].map((at) => zip(String(at).repeat(1000))));
    expect(await Promise.all(files.map((file, at) => put(at, file)))).toEqual(files.map(() => 204));
    expect(await world.db.select({ at: copies.madeAt }).from(copies)).toHaveLength(2);
  });
});
