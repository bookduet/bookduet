import { randomUUID } from 'node:crypto';
import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, or, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import { isAmong } from '../db/among';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { histories, marks, pastBooks, shares, stars, works } from '../db/schema';
import { SAID } from '../history/past';

/** What a reader's app and the website agree on. */
@Injectable()
export class SharedRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** From the first time on it is the same. */
  async of(userId: number): Promise<{ id: string; removed: number[] }> {
    await this.db.insert(shares).values({ userId, id: randomUUID() }).onConflictDoNothing();
    const [{ id, removed }] = await this.db.select().from(shares).where(eq(shares.userId, userId));
    return { id, removed };
  }

  async keepHome(userId: number, home: string[]): Promise<void> {
    await this.db.insert(shares).values({ userId, id: randomUUID(), home }).onConflictDoUpdate({ target: shares.userId, set: { home } });
  }

  /** The works that the reader said aren't for them, one by one. What a history leaves out is in the history. */
  async out(userId: number): Promise<number[]> {
    const { rows } = await this.db.execute<{ id: number }>(sql`
      select coalesce(w.same_as, w.id) as id from ${marks} m join ${works} w on w.id = m.work_id where m.user_id = ${userId} and m.mark = 'Never'
      union select coalesce(w.same_as, w.id) from ${pastBooks} p join ${histories} h on h.id = p.history_id join ${works} w on w.id = p.work_id
      where h.user_id = ${userId} and h.format = ${SAID} and not p.counts`);
    return rows.map(({ id }) => id);
  }

  /** They are for the reader after all. */
  async bringBack(userId: number, workIds: readonly number[]): Promise<void> {
    if (workIds.length === 0) return;
    const same = this.db
      .select({ id: works.id })
      .from(works)
      .where(or(isAmong(works.id, workIds), isAmong(works.sameAs, workIds)));
    await this.db.delete(marks).where(and(eq(marks.userId, userId), eq(marks.mark, 'Never'), inArray(marks.workId, same)));
    const theirs = sql`(select h.id from ${histories} h where h.user_id = ${userId} and h.format = ${SAID})`;
    await this.db
      .update(pastBooks)
      .set({ counts: true })
      .where(and(sql`${pastBooks.historyId} in ${theirs}`, inArray(pastBooks.workId, same)));
  }

  forgetDeleted(): Promise<void> {
    return forgetDeleted(this.db, shares, stars);
  }
}
