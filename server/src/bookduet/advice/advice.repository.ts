import { Inject, Injectable } from '@nestjs/common';
import { inArray, sql, type SQL } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { authors, facts, works } from '../db/schema';
import { fitsOrder, inOrder, ranked, shown, worth, type Counted, type Order } from '../score/order';
import { USUAL_BOOKS } from '../score/score';
import { ownedWorks, type Owned } from '../shelf/owned';
import { readableIn } from '../works/works.repository';

export interface Wish {
  order: Order;
  genre: string | null;
  languages: readonly string[];
  atLeast: number;
  audio: boolean;
  skip: number;
  /** The least score. */
  above?: number;
  /** Only what is in these libraries. */
  owned?: Owned;
  /** Only what one of these sites gives away. */
  givenBy?: readonly string[];
}

export type WishForAuthors = Pick<Wish, 'genre' | 'languages' | 'owned'>;

export interface RankedAuthor {
  name: string;
  books: number;
  score: number;
  /** Over all of their books. */
  ratings: number;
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
      wish.above ? sql`${shown(sql`r.above`)} >= ${wish.above}::float8` : undefined,
      wish.owned ? this.isIn(wish.owned) : undefined,
      wish.givenBy ? isGivenBy(wish.givenBy) : undefined,
    ].filter((each): each is SQL => !!each);
    const { rows } = await this.db.execute<{ id: number; count: number }>(sql`
      with ${ranked(counted)}
      select r.work_id as id, count(*) over ()::int as count from ranked r join ${works} on ${works.id} = r.work_id
      where ${sql.join(fits, sql` and `)} order by ${inOrder(wish.order)} limit ${most} offset ${wish.skip}`);
    return { ids: rows.map((row) => row.id), count: rows[0]?.count ?? 0 };
  }

  /** Those with the best books, over all they wrote. */
  async authors(counted: readonly Counted[], { genre, languages, owned }: WishForAuthors, most: number): Promise<RankedAuthor[]> {
    const fits = [genre ? ofGenre(genre) : undefined, readableIn(languages), owned ? this.isIn(owned) : undefined].filter((each) => !!each);
    const rows = await this.scored(counted, sql.join([sql`true`, ...fits], sql` and `), most);
    return rows.map(({ name, books, score, ratings }) => ({ name, books, score, ratings }));
  }

  async authorScores(counted: readonly Counted[], ids: readonly number[]): Promise<Map<number, number>> {
    if (ids.length === 0) return new Map();
    const rows = await this.scored(counted, inArray(works.authorId, [...ids]), ids.length);
    return new Map(rows.map((row) => [row.id, row.score]));
  }

  private isIn(owned: Owned): SQL {
    return sql`${works.id} in ${ownedWorks(owned, this.db)}`;
  }

  private async scored(counted: readonly Counted[], which: SQL, most: number): Promise<(RankedAuthor & { id: number })[]> {
    // The same as `authorScore`.
    const score = shown(sql`sum(r.above) / (count(*) + ${USUAL_BOOKS}::int)`);
    const { rows } = await this.db.execute<{ id: number; name: string; books: number; score: number; ratings: number }>(sql`
      with ${ranked(counted, which)}
      select a.id, a.name, (select count(*)::int from ${works} w where w.author_id = a.id and w.known) as books,
        ${score} as score, sum(r.ratings)::int as ratings
      from ranked r join ${works} on ${works.id} = r.work_id join ${authors} a on a.id = ${works.authorId}
      group by a.id order by ${worth(score, sql`sum(r.ratings)`)} desc, a.id limit ${most}`);
    return rows;
  }
}

const isGivenBy = (sites: readonly string[]) =>
  sql`exists (select from ${facts} g where g.work_id = ${works.id} and g.address is not null and ${sites.length > 0 ? sql`g.source in (${sql.join([...sites], sql`, `)})` : sql`false`})`;
const ofGenre = (genre: string) => sql`${works.genres} @> array[${genre}]::text[]`;
