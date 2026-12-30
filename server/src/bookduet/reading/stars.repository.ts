import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, or, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import { isAmong } from '../db/among';
import type { Db } from '../db/db';
import { stars, works } from '../db/schema';

const AT_ONCE = 1000;

/** The stars of books that aren't in the libraries, which keep their own. */
@Injectable()
export class StarsRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** What the reader says of these works now. With undefined it is again what their histories say. */
  async keep(userId: number, given: ReadonlyMap<number, number | null | undefined>): Promise<void> {
    if (given.size === 0) return;
    const ids = [...given.keys()];
    const rows = [...given].flatMap(([workId, each]) => (each === undefined ? [] : [{ userId, workId, stars: each }]));
    await this.db.transaction(async (tx) => {
      // Also what was said under the key it had before.
      const same = tx
        .select({ id: works.id })
        .from(works)
        .where(or(isAmong(works.id, ids), isAmong(works.sameAs, ids)));
      await tx.delete(stars).where(and(eq(stars.userId, userId), inArray(stars.workId, same)));
      for (let at = 0; at < rows.length; at += AT_ONCE) {
        await tx
          .insert(stars)
          .values(rows.slice(at, at + AT_ONCE))
          .onConflictDoUpdate({ target: [stars.userId, stars.workId], set: { stars: sql`excluded.stars`, at: new Date() } });
      }
    });
  }
}
