import ffmpeg from '@ffmpeg-installer/ffmpeg';
import { SchedulerRegistry } from '@nestjs/schedule';
import { sql } from 'drizzle-orm';

import type { MadeBook, WordCorrection } from '@bookorbit/types';

import { corrections, madeBooks } from '../../src/bookduet/db/schema';
import { MadeService } from '../../src/bookduet/made/made.service';
import { RoomService } from '../../src/bookduet/made/room.service';
import { CorrectionsService } from '../../src/bookduet/voices/corrections.service';
import { voicesConfig } from '../../src/bookduet/voices/voices.config';
import { VoicesService } from '../../src/bookduet/voices/voices.service';
import { createUserAndLogin, type AuthorizationMatrixE2EContext } from '../e2e/authorization-matrix/authorization-matrix-harness';
import { fakeEngine } from './fake-engine';
import { sample, wrongIn } from './messages';
import { createWorld, type World } from './world';

const A = '\u0301';

describe('Words that a reader corrects', () => {
  let world: World;
  let engine: Awaited<ReturnType<typeof fakeEngine>>;
  let made: MadeService;

  beforeAll(async () => {
    process.env.FFMPEG_PATH = ffmpeg.path;
    world = await createWorld();
    engine = await fakeEngine();
    (world.app.get(voicesConfig.KEY, { strict: false }) as { engineUrl?: string }).engineUrl = engine.url;
    made = world.app.get(MadeService, { strict: false });
    const again = made['again'].bind(made);
    made['again'] = (...what) => {
      changing++;
      return again(...what).finally(() => changing--);
    };
    for (const job of world.app.get(SchedulerRegistry, { strict: false }).getCronJobs().values()) void job.stop();
  }, 60_000);

  beforeEach(() => {
    engine.asked.length = 0;
  });

  afterEach(async () => {
    await world.db.delete(corrections);
    await world.db.delete(madeBooks);
    await settled();
  });

  afterAll(async () => {
    await world?.close();
    await engine?.close();
  });

  /** Until every correction is worked in and nothing is being made. */
  const settled = async () => {
    await vi.waitFor(() => {
      expect(changing).toBe(0);
      expect(made['busy']).toBe(false);
    }, 10_000);
  };
  let changing = 0;
  const said = () => engine.asked.map(({ input }) => input);
  const correct = (word: string, as: string, book?: string, token?: string) =>
    world.ask('PUT', 'voices/corrections', { word, said: as, ...(book ? { book } : {}) }, token);
  const list = async (token?: string) =>
    ((await world.ask('GET', 'voices/corrections', undefined, token)).body as { corrections: WordCorrection[] }).corrections;
  const say = async (text: string, more: object = {}, token = world.adminToken) => {
    engine.asked.length = 0;
    const answer = await world.app.inject({
      method: 'POST',
      url: '/api/v1/bookduet/voices/anna/say',
      headers: { authorization: `Bearer ${token}` },
      payload: { text, ...more },
    });
    expect(answer.statusCode).toBe(200);
    return said();
  };

  it('are said so in that book, or in all, and for nobody else', async () => {
    expect(wrongIn(sample('correction.request'), 'Correction')).toEqual([]);
    expect(await world.ask('PUT', 'voices/corrections', sample('correction.request'))).toEqual({ status: 204, body: null });
    expect(await list()).toEqual([{ id: expect.any(Number) as number, ...(sample('correction.request') as object), word: 'белеве' }]);
    const { book } = sample('correction.request') as { book: string };
    expect(await say('Живёт в Белеве.', { book })).toEqual(['Живёт в Белёве']);
    expect(await say('Живёт в Белеве.', { book: 'another' })).toEqual(['Живёт в Белеве']);
    // The one for a book goes before the one for all.
    await correct('Белеве', `Белеве${A}`);
    await world.ask('PUT', 'voices/corrections', sample('correction.request'));
    expect(await say('Жил в Белеве.', { book })).toEqual(['Жил в Белёве']);
    expect(await say('Жил в Белеве.')).toEqual(['Жил в Белев+е']);
    // Until another is chosen for all of them.
    await correct('Белеве', `Бе${A}леве`);
    expect(await say('Шёл в Белеве.', { book })).toEqual(['Шёл в Б+елеве']);
    expect(await list()).toHaveLength(1);
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    expect(await list(accessToken)).toEqual([]);
    expect(await say('Сидит в Белеве.', { book }, accessToken)).toEqual(['Сидит в Белеве']);
  });

  it('can be changed, and taken back only by their own reader', async () => {
    await correct('воды', `во${A}ды`);
    await correct('Воды', `воды${A}`);
    const [{ id, said: as }, ...others] = await list();
    expect([as, others]).toEqual([`воды${A}`, []]);
    const { accessToken } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await world.ask('DELETE', `voices/corrections/${id}`, undefined, accessToken);
    expect(await list()).toHaveLength(1);
    expect((await world.ask('DELETE', `voices/corrections/${id}`)).status).toBe(204);
    expect(await list()).toEqual([]);
  });

  it('keep the title of their book, and get one that they had not', async () => {
    const send = (said: string, title?: string) =>
      world.ask('PUT', 'voices/corrections', { word: 'замок', said, book: 'k1', ...(title ? { title } : {}) });
    await send('замо\u0301к');
    expect((await list())[0]).not.toHaveProperty('title');
    await send('за\u0301мок', 'Дама с собачкой');
    await send('замо\u0301к');
    expect(await list()).toEqual([expect.objectContaining({ said: 'замо\u0301к', title: 'Дама с собачкой' })]);
    await world.ask('DELETE', `voices/corrections/${(await list())[0]!.id}`);
  });

  it('can be heard before one chooses', async () => {
    const { body } = await world.ask('POST', 'voices/anna/readings', { word: 'Белеве' });
    expect(wrongIn(body, 'Readings')).toEqual([]);
    expect(body).toEqual(sample('readings'));
    expect(wrongIn(sample('readings.request'), 'ReadingsRequest')).toEqual([]);
    await correct('Белеве', 'Белёве', (sample('readings.request') as { book: string }).book);
    expect((await world.ask('POST', 'voices/anna/readings', sample('readings.request'))).body).toMatchObject({ now: 'Белёве' });
    expect((await world.ask('POST', 'voices/arthur/readings', { word: 'Hermione' })).body).toEqual({ now: 'Hermione', readings: [] });
    // What is tried goes before what was kept, and isn't kept itself.
    expect(await say('Был в Белеве.', { book: 'lady', tried: { word: 'Белеве', said: `Бе${A}леве` } })).toEqual(['Был в Б+елеве']);
    expect(await say('Был в Белеве.', { book: 'lady' })).toEqual(['Был в Белёве']);
  });

  describe('in a book that is made', () => {
    const TEXT = [
      ['Глава первая.', 'Она любила воды.', 'Потом ушла.'],
      ['Опять воды.', 'Конец.'],
    ];
    const ask = async (key: string, book?: string, token?: string) => {
      const chapters = TEXT.map((sentences) => ({ sentences }));
      const body = { title: 'Дама', author: 'Чехов', voice: 'anna', atNight: false, chapters, ...(book ? { book } : {}) };
      expect((await world.ask('PUT', `made/${key}`, body, token)).status).toBe(204);
      await settled();
      return engine.asked.splice(0).map(({ input }) => input);
    };
    /** Its sound from other tests. */
    const forget = () => world.app.get(VoicesService, { strict: false }).forget('anna', TEXT.flat());
    const state = async () =>
      ((await world.ask('GET', 'made')).body as { books: MadeBook[] }).books.map((one) => [
        one.key,
        one.state,
        one.chapters.map((each) => each.made),
      ]);

    it('have only their own sentences made again', async () => {
      await ask('a', 'lady');
      await ask('b', 'another');
      expect((await correct('воды', `во${A}ды`, 'lady')).status).toBe(204);
      await settled();
      expect(said()).toEqual(['Она любила в+оды', 'Опять в+оды']);
      expect(await state()).toEqual([
        ['a', 'Ready', [3, 2]],
        ['b', 'Ready', [3, 2]],
      ]);
    });

    it('are said as before once they are taken back', async () => {
      await forget();
      await correct('воды', `во${A}ды`, 'lady');
      await ask('a', 'lady');
      await world.ask('DELETE', `voices/corrections/${(await list())[0].id}`);
      await settled();
      expect(said()).toEqual(['Она любила воды', 'Опять воды']);
      expect(await state()).toEqual([['a', 'Ready', [3, 2]]]);
    });

    it('come into a book that had no name as soon as it has one', async () => {
      await ask('a');
      await correct('воды', 'водицу', 'lady');
      await settled();
      expect(said()).toEqual([]);
      expect(await ask('a', 'lady')).toEqual(['Она любила водицу', 'Опять водицу']);
      expect(await state()).toEqual([['a', 'Ready', [3, 2]]]);
    });

    it('are counted with their sound at night', async () => {
      for (const word of ['воды', 'Потом', 'Конец', 'Опять']) await correct(word, `${word}-то`, 'lady');
      await ask('a', 'lady');
      // What nobody hears here doesn't have to be there.
      await forget();
      await world.app.get(RoomService, { strict: false }).everyDay();
      expect(await state()).toEqual([['a', 'Ready', [3, 2]]]);
    });

    it('come into books of an app that names none only when they are for all', async () => {
      await ask('old');
      await correct('Конец', `Коне${A}ц`, 'lady');
      await settled();
      expect(said()).toEqual([]);
      await correct('Конец', `Коне${A}ц`);
      await settled();
      expect(said()).toEqual(['Кон+ец']);
    });

    it('leave one stopped that is stopped', async () => {
      await ask('a', 'lady');
      await world.db.update(madeBooks).set({ state: 'Stopped' });
      await correct('Опять', `Опя${A}ть`, 'lady');
      await settled();
      expect(said()).toEqual([]);
      expect(await state()).toEqual([['a', 'Stopped', [3, 0]]]);
    });

    it('go with its sound when it is taken away', async () => {
      await correct('Потом', `Пото${A}м`, 'lady');
      await ask('a', 'lady');
      expect(await say('Потом ушла.', { book: 'lady' })).toEqual([]);
      await world.ask('DELETE', 'made/a');
      expect(await say('Потом ушла.', { book: 'lady' })).toEqual(['Пот+ом ушла']);
    });
  });

  it('are refused without harm when they are none', async () => {
    const say = (tried: unknown) => world.ask('POST', 'voices/anna/say', { text: 'Да.', tried });
    expect([(await say([])).status, (await say([{ word: 'Да', said: 'Нет' }])).status]).toEqual([400, 400]);
    expect((await world.ask('DELETE', 'voices/corrections/99999999999')).status).toBe(400);
    const start = performance.now();
    expect((await correct('x'.repeat(900_000) + '\u0000', 'y')).status).toBe(400);
    expect(performance.now() - start).toBeLessThan(5000);
  });

  it('are forgotten with their reader', async () => {
    const { accessToken, userId } = await createUserAndLogin(world as unknown as AuthorizationMatrixE2EContext);
    await correct('воды', `во${A}ды`, undefined, accessToken);
    await correct('воды', `во${A}ды`);
    await world.db.execute(sql`delete from public.users where id = ${userId}`);
    await world.app.get(CorrectionsService, { strict: false }).everyDay();
    expect((await world.db.select().from(corrections)).map((one) => one.userId)).not.toContain(userId);
    expect(await list()).toHaveLength(1);
  });

  it.each([
    [{ word: '', said: 'x' }, 400],
    [{ word: '—', said: 'x' }, 400],
    [{ word: 'x', said: ' ' }, 400],
    [{ word: 'x', said: 'y'.repeat(201) }, 400],
    [{ word: 'x', said: 'y', book: '' }, 400],
    [{ word: 'x', said: 'y', book: 'a\u0000b' }, 400],
    [{ word: 'x\u0000', said: 'y' }, 400],
  ])('are refused when nothing could be said: %j', async (body, status) => {
    expect((await world.ask('PUT', 'voices/corrections', body)).status).toBe(status);
    expect((await world.ask('PUT', 'voices/corrections', { word: 'x', said: 'y' }, '')).status).toBe(401);
    expect(await list()).toEqual([]);
  });
});
