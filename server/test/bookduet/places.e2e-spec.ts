import { sql } from 'drizzle-orm';

import { places } from '../../src/bookduet/db/schema';
import type { DevicePlace, Finished } from '../../src/bookduet/places/places.dto';
import { PlacesService } from '../../src/bookduet/places/places.service';
import { WorksRepository } from '../../src/bookduet/works/works.repository';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { pathsIn, sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

const MINUTE = 60_000;
const GUARD = { title: 'Белая гвардия', author: 'Михаил Булгаков' };

describe('Places in books', () => {
  let world: World;

  const place = (fraction: number, seenAt = Date.now(), more: Partial<DevicePlace> = {}): DevicePlace => ({
    ...{ device: 'phone', name: 'Phone', kind: 'text', fraction, seenAt: Math.round(seenAt), ...more },
  });
  const send = async (book: object, sent: DevicePlace[] = [], now = Date.now(), token?: string) => {
    const answer = await world.ask('POST', 'places', { book, now, places: sent }, token);
    expect(answer.status).toBe(200);
    return (answer.body as { places: DevicePlace[] }).places;
  };
  const keyOf = async (book: object) => {
    await vi.waitFor(async () => expect((await world.ask('POST', 'score', book)).status).toBe(200), 10_000);
    return ((await world.ask('POST', 'score', book)).body as { key: string }).key;
  };

  beforeAll(async () => {
    world = await createWorld();
  }, 60_000);

  afterEach(() => world.db.delete(places));
  afterAll(() => world?.close());

  it('says what the samples say', async () => {
    const said = sample('places') as { places: DevicePlace[]; finished: Finished };
    expect(wrongIn(sample('places.request'), 'PlacesAsked')).toEqual([]);
    expect((await world.ask('POST', 'places', sample('places.request'))).status).toBe(200);
    const answer = await world.ask('POST', 'places', { book: GUARD, now: Date.now(), ...said });
    expect(answer).toEqual({ status: 200, body: said });
    expect(wrongIn(answer.body, 'DevicePlaces')).toEqual([]);
    expect(pathsIn(answer.body)).toEqual(pathsIn(said));
  });

  it('needs a login, a book there is, and a place that makes sense', async () => {
    expect((await world.ask('POST', 'places', {}, '')).status).toBe(401);
    expect((await world.ask('POST', 'places', { book: { title: '...', author: '' }, now: 1 })).status).toBe(404);
    for (const wrong of [{ fraction: 1.1 }, { fraction: -1 }, { kind: 'smell' }, { device: '' }, { seenAt: 1.5 }, { seenAt: 1e20 }, { page: 1e12 }])
      expect((await world.ask('POST', 'places', { book: GUARD, now: 1, places: [{ ...place(0.5), ...wrong }] })).status).toBe(400);
    expect(await send(GUARD)).toEqual([]);
  });

  it('keeps one place for each device, in the text and in the recording', async () => {
    const now = Date.now();
    await send(GUARD, [place(0.1, now - 5 * MINUTE), place(0.2, now - 4 * MINUTE, { kind: 'audio', at: '7080000' })], now);
    await send(GUARD, [place(0.3, now - 3 * MINUTE, { device: 'tablet', name: 'Tablet', chapter: 'Two' })], now);
    const all = await send(GUARD, [place(0.4, now - 2 * MINUTE)], now);
    // The last one first.
    expect(all).toEqual([
      place(0.4, now - 2 * MINUTE),
      place(0.3, now - 3 * MINUTE, { device: 'tablet', name: 'Tablet', chapter: 'Two' }),
      place(0.2, now - 4 * MINUTE, { kind: 'audio', at: '7080000' }),
    ]);
  });

  it('keeps the later of two places, whichever comes first, also when both come at once', async () => {
    const now = Date.now();
    await send(GUARD, [place(0.5, now - MINUTE)], now);
    expect(await send(GUARD, [place(0.1, now - 2 * MINUTE)], now)).toEqual([place(0.5, now - MINUTE)]);
    expect(await send(GUARD, [place(0.7, now), place(0.6, now - 1)], now)).toEqual([place(0.7, now)]);
    await Promise.all(Array.from({ length: 10 }, (_, at) => send(GUARD, [place(at / 10, now + at)], now + at)));
    expect((await send(GUARD, [], now + 9))[0].fraction).toBe(0.9);
  });

  it('is not confused by a phone with a wrong clock', async () => {
    const now = Date.now();
    const HOUR = 60 * MINUTE;
    // It is a day ahead, and later somebody sets it right.
    const ahead = now + 24 * HOUR;
    const [there] = await send(GUARD, [place(0.2, ahead - MINUTE)], ahead);
    expect(Math.abs(there.seenAt - (ahead - MINUTE))).toBeLessThan(MINUTE / 2);
    const [real] = await send(GUARD, [], now);
    expect(Math.abs(real.seenAt - (now - MINUTE))).toBeLessThan(MINUTE / 2);
    expect((await send(GUARD, [place(0.3, now)], now))[0].fraction).toBe(0.3);
    // One that is a year behind is still the last one read.
    const behind = now - 365 * 24 * HOUR;
    expect((await send(GUARD, [place(0.4, behind, { device: 'old' })], behind))[0]).toMatchObject({ device: 'old', fraction: 0.4 });
    // Whatever a device says, no place is from the future.
    await send(GUARD, [place(0.9, ahead, { device: 'web' })], now);
    expect((await send(GUARD, [], now)).every((each) => each.seenAt <= Date.now())).toBe(true);
  });

  it('lets a device that is a few minutes slow be the last one', async () => {
    const now = Date.now();
    const slow = now - 4 * MINUTE;
    await send(GUARD, [place(0.2, now - 3 * MINUTE)], now);
    await send(GUARD, [place(0.6, slow, { device: 'slow' })], slow);
    const all = await send(GUARD, [], now);
    expect(all.map((each) => each.device)).toEqual(['slow', 'phone']);
    expect(Math.abs(all[0].seenAt - now)).toBeLessThan(MINUTE / 2);
  });

  it('keeps what was said last about the book being finished, on whichever device', async () => {
    const said = async (finished?: Finished, now = Date.now(), book: object = GUARD) => {
      const answer = await world.ask('POST', 'places', { book, now, finished });
      expect(answer.status).toBe(200);
      expect(wrongIn(answer.body, 'DevicePlaces')).toEqual([]);
      return (answer.body as { finished?: Finished }).finished;
    };
    const now = Date.now();
    expect(await said()).toBeUndefined();
    const finished = { at: now - 9 * MINUTE, saidAt: now - 8 * MINUTE };
    expect(await said(finished, now)).toEqual(finished);
    // Beside the places, not among them.
    expect(await send(GUARD, [place(0.5, now)], now)).toEqual([place(0.5, now)]);
    const again = { saidAt: now - 5 * MINUTE };
    expect(await said(again, now)).toEqual(again);
    expect(await said({ at: now - 6 * MINUTE, saidAt: now - 6 * MINUTE }, now)).toEqual(again);
    // Told by a phone that is a day ahead.
    const day = 24 * 60 * MINUTE;
    await said({ at: now + day - MINUTE, saidAt: now + day }, now + day);
    const there = (await said(undefined, now))!;
    expect(Math.abs(there.at! - (now - MINUTE))).toBeLessThan(MINUTE / 2);
    expect(there.saidAt).toBeLessThanOrEqual(Date.now());
    // By its other name too.
    expect(await said(undefined, now, { title: 'Belaya gvardiya', author: 'Mikhail Bulgakov' })).toEqual(there);
    // Read long ago: such a day comes from a history.
    const in1965 = { at: Date.UTC(1965, 0, 1), saidAt: now - MINUTE };
    expect(await said(in1965, now, { title: 'Dune', author: 'Frank Herbert' })).toEqual(in1965);
    for (const wrong of [{}, { at: 'x', saidAt: 1 }, { at: 1.5, saidAt: 1 }, { saidAt: -1 }])
      expect((await world.ask('POST', 'places', { book: GUARD, now, finished: wrong })).status).toBe(400);
  });

  it('knows the book by any of its names, and after two turn out to be the same', async () => {
    const now = Date.now();
    await keyOf(GUARD);
    await send(GUARD, [place(0.5, now)], now);
    expect(await send({ title: 'Belaya gvardiya', author: 'Mikhail Bulgakov' }, [], now)).toHaveLength(1);

    const [one, other] = [
      { title: 'A file', author: 'Someone' },
      { title: 'Another file', author: 'Someone' },
    ];
    await send(one, [place(0.1, now - MINUTE), place(0.3, now, { device: 'web' })], now);
    await send(other, [place(0.2, now)], now);
    const works = world.app.get(WorksRepository, { strict: false });
    const { rows } = await world.db.execute<{ id: number }>(
      sql`select id from bookduet_own.works where title in ('A file', 'Another file') order by id`,
    );
    await works.alone((tx) => works.merge(rows[0].id, rows[1].id, tx));
    const both = [place(0.2, now), place(0.3, now, { device: 'web' })];
    for (const book of [one, other]) expect(await send(book, [], now)).toEqual(both);
  });

  it("shows nobody another reader's places, and forgets those of deleted users", async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await send(GUARD, [place(0.5)]);
    expect(await send(GUARD, [place(0.1)], Date.now(), accessToken)).toHaveLength(1);
    await world.db.execute(sql`delete from public.users where id = ${userId}`);
    await world.app.get(PlacesService, { strict: false }).everyDay();
    expect(await world.db.select().from(places)).toHaveLength(1);
  });
});
