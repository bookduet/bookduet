import { sql, type SQL } from 'drizzle-orm';

import { facts, works } from '../db/schema';
import { scaleOf, measured } from './scales';
import { CAUTION, MANY, STEP, TYPICAL, UNPROVEN } from './score';

/** Whose numbers count for a reader: a site, and the country when it differs by country. */
export interface Counted {
  source: string;
  country: string;
}

/** From so many ratings on, a score is more than the word of a few. `Worth.kt` in the app has the same number. */
const SOME = 100;

/** Many ratings and a high score together, the highest score that more than a few gave, or few readers and a high score. */
export type Order = 'loved' | 'highest' | 'gems';

/**
 * The same sums as in `score.ts`, for all works at once: a `with` list whose last part, `ranked`, has a row for each
 * work somebody rated: `work_id`, `ratings`, `above`, `safe` and `step`. With [which], only those works are looked at,
 * and `step` compares them with each other instead of with all.
 */
export function ranked(counted: readonly Counted[], which: SQL = sql`true`): SQL {
  const scales = counted.map(({ source, country }) => {
    const scale = scaleOf(source, 5);
    const numbers = [scale.usual, scale.apart, scale.voters, scale.floor, scale.trust].map((number) => sql`${number}::float8`);
    return sql`(${source}::text, ${country}::text, ${measured.includes(source)}::boolean, ${sql.join(numbers, sql`, `)})`;
  });
  const none = sql`('', '', true, 1::float8, 1::float8, 1::float8, 1::float8, 0::float8)`;
  // A site nobody measured is taken to spread its ratings over its own scale as the others do over 5.
  const share = sql`(case when s.measured then 1 else f.out_of / 5.0 end)`;
  return sql`
    scales (source, country, measured, usual, apart, voters, floor, trust) as (values ${scales.length > 0 ? sql.join(scales, sql`, `) : none}),
    marks as (
      select f.work_id, f.source, f.ratings,
        nullif(coalesce(f.readers, f.ratings), 0) as readers,
        (f.value - s.usual * ${share}) / (s.apart * ${share}) as above,
        s.trust * (s.apart * ${share}) ^ 2 / ((s.voters * ${share}) ^ 2 / nullif(f.ratings, 0) + (s.floor * ${share}) ^ 2) as weight
      from ${facts} f
      join scales s on s.source = f.source and s.country = f.country
      join ${works} on ${works.id} = f.work_id and ${works.known} and ${which}
      where coalesce(f.readers, f.ratings) > 0
    ),
    crowds as (
      select source, avg(ln(readers)) as usual, stddev_pop(ln(readers)) as apart from marks where readers > 0 group by source
    ),
    summed as (
      select m.work_id, sum(m.ratings)::int as ratings, sum(m.weight * m.above) / (1 + sum(m.weight)) as above, 1 + sum(m.weight) as weight,
        coalesce(avg(case when m.readers is null then null when c.apart > 0 then (ln(m.readers) - c.usual) / c.apart else 0 end), 0) as step
      from marks m left join crowds c on c.source = m.source
      group by m.work_id having sum(m.weight) > 0
    ),
    ranked as (select work_id, ratings, above, above - ${CAUTION}::float8 / sqrt(weight) as safe, step from summed)`;
}

export function inOrder(order: Order): SQL {
  if (order === 'highest') return sql`r.above desc, r.ratings desc, r.work_id`;
  if (order === 'gems') return sql`r.safe desc, r.work_id`;
  return sql`${worth(shown(sql`r.above`), sql`r.ratings`)} desc, r.work_id`;
}

/** The score as the reader sees it. */
export const shown = (above: SQL) => sql`round(least(5, greatest(1, ${TYPICAL}::float8 + ${STEP}::float8 * ${above}))::numeric, 2)::float8`;

/** The same as `worthOf`. */
export const worth = (score: SQL, ratings: SQL) => sql`(${score} * ${ratings} + ${UNPROVEN * MANY}::float8) / (${ratings} + ${MANY}::float8)`;

/** A gem is better than most and read by fewer than most. The highest score of a few friends is no news. */
export function fitsOrder(order: Order): SQL {
  if (order === 'highest') return sql`r.ratings >= ${SOME}::int`;
  return order === 'gems' ? sql`r.safe > 0 and r.step < 0` : sql`true`;
}
