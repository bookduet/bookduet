import { sql } from 'drizzle-orm';

import { places } from '../../src/bookduet/db/schema';
import type { DevicePlace } from '../../src/bookduet/places/places.dto';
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
    const said = sample('places') as { places: DevicePlace[] };
    expect(wrongIn(sample('places.request'), 'PlacesAsked')).toEqual([]);
    expect((await world.ask('POST', 'places', sample('places.request'))).status).toBe(200);
    const key = await keyOf(GUARD);
    const answer = await world.ask('PUT', `places/${key}`, said);
    expect(answer).toEqual({ status: 200, body: said });
    expect(wrongIn(answer.body, 'DevicePlaces')).toEqual([]);
    expect(pathsIn(answer.body)).toEqual(pathsIn(said));
    expect(await world.ask('GET', `places/${key}`)).toEqual({ status: 200, body: said });
  });

  it('needs a login, a book there is, and a place that makes sense', async () => {
    for (const [method, path] of [
      ['GET', 'places/w1'],
      ['PUT', 'places/w1'],
      ['POST', 'places'],
    ] as const)
      expect((await world.ask(method, path, method === 'GET' ? undefined : {}, '')).status).toBe(401);
    for (const key of ['w999999', 'nothing', 'w99999999999999'])
      for (const method of ['GET', 'PUT'] as const)
        expect((await world.ask(method, `places/${key}`, method === 'GET' ? undefined : { places: [] })).status).toBe(404);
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
    // Without a word about the clock, no place is from the future.
    const key = await keyOf(GUARD);
    await world.ask('PUT', `places/${key}`, { places: [place(0.9, ahead, { device: 'web' })] });
    expect((await send(GUARD, [], now)).every((each) => each.seenAt <= Date.now())).toBe(true);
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
    const { rows } = await world.db.execute<{ id: number }>(sql`select id from bookduet.works where title in ('A file', 'Another file') order by id`);
    await works.alone((tx) => works.merge(rows[0].id, rows[1].id, tx));
    const both = [place(0.2, now), place(0.3, now, { device: 'web' })];
    for (const book of [one, other]) expect(await send(book, [], now)).toEqual(both);
    expect((await world.ask('GET', `places/w${rows[1].id}`)).body).toEqual({ places: both });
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
