import { sql } from 'drizzle-orm';
import type { AnyPgColumn, PgTable } from 'drizzle-orm/pg-core';

import type { Db } from './db';

/** Users belong to BookOrbit, which doesn't tell us when one is deleted. */
export async function forgetDeleted(db: Db, ...tables: (PgTable & { userId: AnyPgColumn })[]): Promise<void> {
  for (const table of tables) await db.delete(table).where(isGone(table.userId));
}

export const isGone = (userId: AnyPgColumn) => sql`${userId} not in (select id from public.users)`;
