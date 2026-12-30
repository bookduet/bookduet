import { Inject, Injectable } from '@nestjs/common';
import { and, eq, inArray, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { asked, facts, lists, narrations } from '../db/schema';
import type { Found } from './info-source';

export type Fact = typeof facts.$inferSelect;
export type FactNarration = typeof narrations.$inferSelect;
export type List = typeof lists.$inferSelect;

/** What sites said, and when. */
@Injectable()
export class InfoRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  async facts(works: readonly number[]): Promise<Fact[]> {
    return works.length === 0
      ? []
      : this.db
          .select()
          .from(facts)
          .where(inArray(facts.workId, [...works]));
  }

  narrations(work: number): Promise<FactNarration[]> {
    return this.db.select().from(narrations).where(eq(narrations.workId, work));
  }

  /**
   * Null when the site doesn't have it, which is worth remembering too. [depth] is as in the table. A search may find
   * another entry of the same book: that one's ratings count only when there are more of them.
   */
  async tell(workId: number, source: string, country: string, found: Found | null, depth: number): Promise<void> {
    const rated = found?.value && found.ratings && found.ratings > 0;
    const told = {
      value: rated ? found.value! : null,
      outOf: rated ? (found.outOf ?? 5) : null,
      ratings: rated ? found.ratings! : 0,
      readers: found?.readers ?? null,
      address: found?.address ?? null,
      entry: rated ? found.id : null,
      depth,
      at: new Date(),
    };
    const isMeant = sql`${facts.entry} is null or ${facts.entry} = ${told.entry} or ${facts.ratings} < ${told.ratings}`;
    await this.db.transaction(async (tx) => {
      await tx
        .insert(facts)
        .values({ workId, source, country, ...told })
        .onConflictDoUpdate({
          target: [facts.workId, facts.source, facts.country],
          set: { ...told, depth: sql`greatest(${facts.depth}, ${depth})` },
          setWhere: depth > 0 ? undefined : isMeant,
        });
      if (!found?.narrations) return;
      await tx.delete(narrations).where(and(eq(narrations.workId, workId), eq(narrations.source, source), eq(narrations.country, country)));
      if (found.narrations.length > 0) await tx.insert(narrations).values(found.narrations.map((each) => ({ workId, source, country, ...each })));
    });
  }

  lists(source: string, country: string): Promise<List[]> {
    return this.db
      .select()
      .from(lists)
      .where(and(eq(lists.source, source), eq(lists.country, country)))
      .orderBy(lists.place);
  }

  async setLists(source: string, country: string, now: { id: string; name: string; audio: boolean; works: number[] }[]): Promise<void> {
    await this.db.transaction(async (tx) => {
      await tx.delete(lists).where(and(eq(lists.source, source), eq(lists.country, country)));
      const at = new Date();
      if (now.length > 0) await tx.insert(lists).values(now.map((list, place) => ({ source, country, place, at, ...list })));
    });
  }

  async askedAt(source: string, question: string): Promise<number> {
    const [row] = await this.db
      .select()
      .from(asked)
      .where(and(eq(asked.source, source), eq(asked.question, question)));
    return row?.at.getTime() ?? 0;
  }

  async setAsked(source: string, question: string): Promise<void> {
    const at = new Date();
    await this.db
      .insert(asked)
      .values({ source, question, at })
      .onConflictDoUpdate({ target: [asked.source, asked.question], set: { at } });
  }

  async forgetAsked(days: number): Promise<void> {
    await this.db.delete(asked).where(sql`${asked.at} < now() - make_interval(days => ${days})`);
  }
}
