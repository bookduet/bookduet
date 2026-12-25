import { Inject, Injectable } from '@nestjs/common';
import { sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { works } from '../db/schema';
import { ranked, type Counted } from '../score/order';

/** What is usual, among all books there are. */
@Injectable()
export class TasteRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** How many read a book on each site and in each language, by `crowdOf`. As logarithms, as in `score.ts`. */
  async crowds(counted: readonly Counted[]): Promise<Map<string, { usual: number; apart: number }>> {
    const { rows } = await this.db.execute<{ source: string; language: string; usual: number; apart: number }>(sql`
      with ${ranked(counted)} select source, language, usual::float8, apart::float8 from crowds`);
    return new Map(rows.map(({ source, language, usual, apart }) => [crowdOf(source, language), { usual, apart }]));
  }

  /** Which part of all books each genre has. */
  async genres(): Promise<Map<string, number>> {
    const { rows } = await this.db.execute<{ genre: string; share: number }>(sql`
      select genre, count(*)::float8 / (select count(*) from ${works} where ${works.known} and cardinality(${works.genres}) > 0) as share
      from ${works}, unnest(${works.genres}) genre where ${works.known} group by genre order by count(*) desc, genre`);
    return new Map(rows.map(({ genre, share }) => [genre, share]));
  }
}

export const crowdOf = (source: string, language: string | null) => `${source}|${language ?? ''}`;
