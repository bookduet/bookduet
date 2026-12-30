import { randomBytes } from 'node:crypto';
import { sql } from 'drizzle-orm';
import { expect, vi } from 'vitest';

import { BUILT_IN } from '../../src/bookduet/info/info-sources';
import type { InfoSource } from '../../src/bookduet/info/info-source';
import { Sites } from '../../src/bookduet/info/sites';
import { closeE2EContext, createE2EContext, type E2EContext } from '../e2e/app-harness';
import { fakeSites, type Answer } from './sites';

export interface World extends E2EContext {
  /** Every address the sites were asked for. */
  asked: string[];
  /** What each host answers. A test may change it. */
  sites: Record<string, Answer>;
  ask(method: 'GET' | 'POST' | 'PUT' | 'DELETE', path: string, body?: unknown, token?: string): Promise<{ status: number; body: unknown }>;
  /** Waits until Open Library's file, or another, is read. */
  fileRead(source: string): Promise<void>;
  close(): Promise<void>;
}

/** The whole server with an empty BookDuet part, and made-up sites that answer at once. */
export async function createWorld(options: { realMetadata?: boolean; multipart?: boolean } = {}): Promise<World> {
  process.env.BOOK_REQUEST_ENCRYPTION_KEY = randomBytes(32).toString('hex');
  const context = await createE2EContext({ isolateAppData: true, ...options });
  const { app, db, adminToken } = context;
  await empty(db);
  const { web, asked, sites } = fakeSites();
  Object.assign(app.get(Sites, { strict: false }), { web });
  for (const source of app.get<InfoSource[]>(BUILT_IN, { strict: false })) Object.assign(source, { pace: { everyMs: 0 } });
  return {
    ...context,
    asked,
    sites,
    ask: async (method, path, body, token = adminToken) => {
      const headers = token ? { authorization: `Bearer ${token}` } : {};
      const answer = await app.inject({
        method,
        url: `/api/v1/bookduet/${path}`,
        headers,
        ...(body === undefined ? {} : { payload: body as object }),
      });
      return { status: answer.statusCode, body: answer.body ? (JSON.parse(answer.body) as unknown) : null };
    },
    fileRead: (source) =>
      vi.waitFor(
        async () => {
          const { rows } = await db.execute(sql`select 1 from bookduet_own.asked where source = ${source} and question = 'file'`);
          expect(rows).toHaveLength(1);
        },
        { timeout: 20_000, interval: 50 },
      ),
    close: () => closeE2EContext(context),
  };
}

async function empty(db: E2EContext['db']): Promise<void> {
  const { rows } = await db.execute<{ name: string }>(sql`select tablename as name from pg_tables where schemaname = 'bookduet_own'`);
  await db.execute(sql.raw(`truncate ${rows.map((row) => `bookduet_own.${row.name}`).join(', ')} restart identity`));
  // They stay when the library of an earlier test is deleted.
  await db.execute(sql`delete from public.authors`);
}

/** Sends a file as a browser does. */
export async function sendFile(world: World, path: string, name: string, content: string | Buffer, token = world.adminToken) {
  const form = new FormData();
  form.set('file', new File([new Uint8Array(Buffer.from(content))], name));
  const sent = new Response(form);
  const answer = await world.app.inject({
    method: 'POST',
    url: `/api/v1/bookduet/${path}`,
    headers: { authorization: `Bearer ${token}`, 'content-type': sent.headers.get('content-type')! },
    payload: Buffer.from(await sent.arrayBuffer()),
  });
  return { status: answer.statusCode, body: JSON.parse(answer.body) as unknown };
}
