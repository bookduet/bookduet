import { Inject, Injectable } from '@nestjs/common';
import { inArray, sql, type SQL } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { authors, works } from '../db/schema';
import { fitsOrder, inOrder, ranked, type Counted, type Order } from '../score/order';
import { STEP, TYPICAL, USUAL_BOOKS } from '../score/score';
import { readableIn } from '../works/works.repository';

export interface Wish {
  order: Order;
  genre: string | null;
  languages: readonly string[];
  atLeast: number;
  audio: boolean;
  skip: number;
}

export interface RankedAuthor {
  name: string;
  books: number;
  score: number;
}

/** The lists over all works, whose scores depend on the sites a reader uses. */
@Injectable()
export class AdviceRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  async best(counted: readonly Counted[], wish: Wish, most: number): Promise<{ ids: number[]; count: number }> {
    const fits = [
      fitsOrder(wish.order),
      wish.genre ? ofGenre(wish.genre) : undefined,
      readableIn(wish.languages),
      wish.atLeast > 0 ? sql`r.ratings >= ${wish.atLeast}` : undefined,
      wish.audio ? sql`${works.audio}` : undefined,
    ].filter((each): each is SQL => !!each);
    const { rows } = await this.db.execute<{ id: number; count: number }>(sql`
      with ${ranked(counted)}
      select r.work_id as id, count(*) over ()::int as count from ranked r join ${works} on ${works.id} = r.work_id
      where ${sql.join(fits, sql` and `)} order by ${inOrder(wish.order)} limit ${most} offset ${wish.skip}`);
    return { ids: rows.map((row) => row.id), count: rows[0]?.count ?? 0 };
  }

  /** Those with the best books, over all they wrote. */
  async authors(counted: readonly Counted[], genre: string | null, most: number): Promise<RankedAuthor[]> {
    const rows = await this.scored(counted, genre ? ofGenre(genre) : sql`true`, most);
    return rows.map(({ name, books, score }) => ({ name, books, score }));
  }

  async authorScores(counted: readonly Counted[], ids: readonly number[]): Promise<Map<number, number>> {
    if (ids.length === 0) return new Map();
    const rows = await this.scored(counted, inArray(works.authorId, [...ids]), ids.length);
    return new Map(rows.map((row) => [row.id, row.score]));
  }

  private async scored(counted: readonly Counted[], which: SQL, most: number): Promise<(RankedAuthor & { id: number })[]> {
    // The same as `authorScore`.
    const { rows } = await this.db.execute<{ id: number; name: string; books: number; score: number }>(sql`
      with ${ranked(counted)}
      select a.id, a.name, (select count(*)::int from ${works} w where w.author_id = a.id and w.known) as books,
        round(least(5, greatest(1, ${TYPICAL}::float8 + ${STEP}::float8 * sum(r.above) / (count(*) + ${USUAL_BOOKS}::int)))::numeric, 2)::float8 as score
      from ranked r join ${works} on ${works.id} = r.work_id join ${authors} a on a.id = ${works.authorId}
      where ${which} group by a.id order by score desc, sum(r.ratings) desc, a.id limit ${most}`);
    return rows;
  }
}

const ofGenre = (genre: string) => sql`${works.genres} @> array[${genre}]::text[]`;
