import { gzipSync } from 'node:zlib';

import { SiteProblem, type InfoSource } from './info-source';
import { Sites, web, type Web } from './sites';

const source = (more: Partial<InfoSource> = {}): InfoSource => ({
  id: 'site',
  name: 'Site',
  about: '',
  kind: 'Ratings',
  pace: { everyMs: 1000 },
  keepsDays: 1,
  ...more,
});
const reader = { country: 'GB', token: null };
const page = 'https://site.test/a';

function world(...answers: (Response | Error)[]) {
  const asked: { address: string; init: RequestInit; at: number }[] = [];
  const answer: Web = (address, init) => {
    asked.push({ address, init, at: Date.now() });
    const next = answers.shift() ?? new Response('ok');
    return next instanceof Error ? Promise.reject(next) : Promise.resolve(next);
  };
  return { sites: new Sites(answer), asked };
}

/** Lets time pass until it is there. */
async function after<T>(answer: Promise<T>): Promise<T> {
  const settled = answer.then(
    (value) => ({ value }),
    (error: unknown) => ({ error }),
  );
  await vi.advanceTimersByTimeAsync(60_000);
  const how = await settled;
  if ('error' in how) throw how.error;
  return how.value;
}

describe('Sites', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('keeps the pace of a site, and lets those who wait go first', async () => {
    const { sites, asked } = world();
    const [patient, urgent] = [sites.ask(source(), reader), sites.ask(source(), { ...reader, urgent: true })];
    await after(Promise.all([patient.text(`${page}/1`), patient.text(`${page}/2`), urgent.text(`${page}/3`)]));
    expect(asked.map((each) => each.address.at(-1))).toEqual(['3', '1', '2']);
    expect(asked[1].at - asked[0].at).toBeGreaterThanOrEqual(1000);
    expect(asked[2].at - asked[1].at).toBeGreaterThanOrEqual(1000);
  });

  it('asks no more than the site allows in a day', async () => {
    const { sites, asked } = world();
    const few = source({ pace: { everyMs: 0, perDay: 2 } });
    const ask = sites.ask(few, reader);
    await after(Promise.all([ask.text(page), ask.text(page)]));
    expect(sites.open(few)).toBe(false);
    await expect(after(ask.text(page))).rejects.toMatchObject({ kind: 'later' });
    expect(asked).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(86_400_000);
    expect(sites.open(few)).toBe(true);
  });

  it('keeps some of the day for books that somebody opens', async () => {
    const { sites, asked } = world();
    const few = source({ pace: { everyMs: 0, perDay: 5 } });
    const [patient, urgent] = [sites.ask(few, reader), sites.ask(few, { ...reader, urgent: true })];
    const all = [1, 2, 3, 4, 5].map((n) =>
      patient.text(`${page}/${n}`).then(
        () => 'answered',
        () => 'refused',
      ),
    );
    expect(await after(Promise.all(all))).toEqual(['answered', 'answered', 'answered', 'answered', 'refused']);
    expect([sites.open(few, null, false), sites.open(few)]).toEqual([false, true]);
    await after(urgent.text(page));
    expect(asked).toHaveLength(5);
  });

  it('stays away as long as a busy site says, and a day when it refuses', async () => {
    const { sites, asked } = world(new Response('', { status: 429, headers: { 'retry-after': '3600' } }), new Response('', { status: 403 }));
    const ask = sites.ask(source(), reader);
    await expect(after(ask.text(page))).rejects.toMatchObject({ kind: 'busy', waitMs: 3_600_000 });
    await expect(after(ask.text(page))).rejects.toMatchObject({ kind: 'later' });
    expect(asked).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(3_600_000);
    await expect(after(ask.text(page))).rejects.toMatchObject({ kind: 'refused' });
    await vi.advanceTimersByTimeAsync(80_000_000);
    expect(sites.open(source())).toBe(false);
  });

  it("doesn't close a site to all when one reader's key is refused", async () => {
    const { sites } = world(new Response('', { status: 401 }));
    await expect(after(sites.ask(source(), { ...reader, token: 'k' }).text(page))).rejects.toMatchObject({ kind: 'refused' });
    expect(sites.open(source())).toBe(true);
  });

  it("doesn't try a refused key again for a day, and goes on with the keys of others", async () => {
    const { sites, asked } = world(new Response('', { status: 401 }));
    const [wrong, right] = ['wrong', 'right'].map((token) => sites.ask(source(), { ...reader, token }));
    for (let time = 0; time < 3; time++) await expect(after(wrong.text(page))).rejects.toMatchObject({ kind: time === 0 ? 'refused' : 'later' });
    expect(asked).toHaveLength(1);
    expect(sites.open(source(), 'wrong')).toBe(false);
    expect(await after(right.text(page))).toBe('ok');
    await vi.advanceTimersByTimeAsync(86_400_000);
    expect(await after(wrong.text(page))).toBe('ok');
  });

  it('gives a site a rest when its answer turns out to be a puzzle', async () => {
    const { sites } = world();
    sites.heed(source(), null, new SiteProblem('later', 'its file is not read yet'));
    sites.heed(source(), null, new SiteProblem('broken', 'not JSON'));
    expect(sites.open(source())).toBe(true);
    sites.heed(source(), null, new SiteProblem('refused', 'a puzzle'));
    await vi.advanceTimersByTimeAsync(80_000_000);
    expect(sites.open(source())).toBe(false);
  });

  it('gives nothing for a missing page, and a problem for what is no answer', async () => {
    const { sites } = world(
      new Response('', { status: 404 }),
      new Response('<html>'),
      new Response('', { status: 500 }),
      new TypeError('no network'),
    );
    const ask = sites.ask(source({ pace: { everyMs: 0 } }), reader);
    expect(await after(ask.json(page))).toBeNull();
    await expect(after(ask.json(page))).rejects.toMatchObject({ kind: 'broken' });
    await expect(after(ask.json(page))).rejects.toMatchObject({ kind: 'broken' });
    await expect(after(ask.json(page))).rejects.toMatchObject({ kind: 'broken', message: 'TypeError' });
  });

  it('takes a key nowhere but to the site it is for', async () => {
    const to = (address: string) => new Response('', { status: 302, headers: { location: address } });
    const { sites, asked } = world(to('/b'), to('https://elsewhere.test/c'), new Response('there'));
    expect(await after(sites.ask(source(), reader).text(page, { headers: { authorization: 'Bearer secret' } }))).toBe('there');
    expect(asked.map((each) => each.address)).toEqual([page, 'https://site.test/b', 'https://elsewhere.test/c']);
    expect(asked.map((each) => (each.init.headers as Record<string, string>).authorization)).toEqual(['Bearer secret', 'Bearer secret', undefined]);
  });

  it('takes no key from a safe address to one anybody can listen to', async () => {
    const { sites, asked } = world(new Response('', { status: 302, headers: { location: 'http://site.test/a' } }));
    await after(sites.ask(source(), reader).text(page, { headers: { authorization: 'Bearer secret' } }));
    expect((asked[1].init.headers as Record<string, string>).authorization).toBeUndefined();
  });

  it('gives up on a site that sends it round in circles', async () => {
    const round = () => new Response('', { status: 302, headers: { location: page } });
    const { sites } = world(round(), round(), round(), round(), round());
    await expect(after(sites.ask(source(), reader).text(page))).rejects.toMatchObject({ kind: 'broken' });
  });

  it('says who it is, and never that it is a browser', async () => {
    const { sites, asked } = world();
    await after(sites.ask(source(), reader).text(page));
    expect((asked[0].init.headers as Record<string, string>)['user-agent']).toMatch(/^BookDuet/);
  });
});

describe('Sites, with real time', () => {
  it('reads a large file line by line, packed or not', async () => {
    const packed = new Uint8Array(gzipSync('one\ntwo\n'));
    const { sites } = world(
      new Response(packed, { headers: { 'content-type': 'application/x-gzip' } }),
      new Response('three\nfour'),
      new Response(packed.slice(0, 12)),
    );
    const ask = sites.ask(source({ pace: { everyMs: 0 } }), reader);
    const lines = async (address: string) => {
      const all: string[] = [];
      for await (const line of ask.lines(address)) all.push(line);
      return all;
    };
    expect(await lines(page)).toEqual(['one', 'two']);
    expect(await lines(page)).toEqual(['three', 'four']);
    await expect(lines(`${page}.gz`)).rejects.toThrow();
  });

  it.each(['http://127.0.0.1/', 'http://192.168.1.1/', 'http://169.254.169.254/latest', 'http://[::1]/', 'http://localhost/', 'file:///etc/passwd'])(
    'never opens %s',
    async (address) => {
      const ask = new Sites(web).ask(source({ pace: { everyMs: 0 } }), reader);
      await expect(ask.text(address)).rejects.toMatchObject({ kind: 'broken' });
    },
  );

  it('never follows a site to an address inside the network', async () => {
    const inside: Web = (address, init) =>
      address === page ? Promise.resolve(new Response('', { status: 302, headers: { location: 'http://127.0.0.1:1/' } })) : web(address, init);
    await expect(new Sites(inside).ask(source(), reader).text(page)).rejects.toMatchObject({ kind: 'broken' });
  });
});
