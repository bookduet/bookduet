import { Inject, Injectable } from '@nestjs/common';
import { eq, sql, type SQL } from 'drizzle-orm';

import type { TasteChange } from '@bookorbit/types';
import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { histories, marks, pastBooks, tastes, works } from '../db/schema';

export type SaidTaste = Required<TasteChange>;

/** What a reader said of their taste, and which books are kept out of it. */
@Injectable()
export class MineRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  async said(userId: number): Promise<SaidTaste> {
    const [row] = await this.db.select().from(tastes).where(eq(tastes.userId, userId));
    return { words: row?.words ?? '', likes: row?.likes ?? [], never: row?.never ?? [], popular: row?.popular ?? 2 };
  }

  async say(userId: number, change: TasteChange): Promise<void> {
    const { words, likes, never, popular } = change;
    const set = { ...{ words, likes, never, popular } };
    if (Object.values(set).every((each) => each === undefined)) return;
    await this.db
      .insert(tastes)
      .values({ userId, ...set })
      .onConflictDoUpdate({ target: tastes.userId, set });
  }

  /** The books that shape nothing, those that the reader refused first. */
  async keptOut(userId: number): Promise<{ workId: number | null; past: number | null; title: string; author: string }[]> {
    const { rows } = await this.db.execute<{ workId: number | null; past: number | null; title: string; author: string }>(sql`
      select work_id as "workId", past, title, author from (${this.out(userId)}) o order by past nulls first, at desc nulls last, title`);
    return rows;
  }

  async countOut(userId: number): Promise<number> {
    const { rows } = await this.db.execute<{ count: number }>(sql`select count(*)::int as count from (${this.out(userId)}) o`);
    return rows[0].count;
  }

  async worksOut(userId: number): Promise<number[]> {
    const { rows } = await this.db.execute<{ id: number }>(sql`select distinct work_id as id from (${this.out(userId)}) o where work_id is not null`);
    return rows.map(({ id }) => id);
  }

  /** The reader's "Not for me", and what they left out of their histories. A book is there once, in however many it is. */
  private out(userId: number): SQL {
    const real = sql`coalesce(w.same_as, w.id)`;
    return sql`
      select distinct on (${real}) ${real} as work_id, null::int as past, w.title, w.author, m.at::date as at
      from ${marks} m join ${works} w on w.id = m.work_id where m.user_id = ${userId} and m.mark = 'Never'
      union all
      (select distinct on (coalesce(${real}::text, p.same)) ${real}, p.id, p.title, p.author, coalesce(p.finished_on, p.started_on)
      from ${pastBooks} p join ${histories} h on h.id = p.history_id left join ${works} w on w.id = p.work_id
      where h.user_id = ${userId} and h.done and not p.counts and not exists (
        select 1 from ${marks} n join ${works} v on v.id = n.work_id
        where n.user_id = ${userId} and n.mark = 'Never' and coalesce(v.same_as, v.id) = ${real})
      order by coalesce(${real}::text, p.same), p.id)`;
  }
}
