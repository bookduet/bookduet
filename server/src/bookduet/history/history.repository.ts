import { Inject, Injectable } from '@nestjs/common';
import { and, desc, eq, inArray, sql, type SQL } from 'drizzle-orm';

import type { BroughtHistory, HistoryGroup, HistoryOrder } from '@bookorbit/types';
import { DB } from '../../db/db.module';
import { isAmong } from '../db/among';
import type { Db, Tx } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { histories, libraryWorks, pastBooks, pastSittings, tastes, works } from '../db/schema';
import type { FoundSitting } from './files/found';
import { grouped } from './files/grouped';
import type { Kept, Past } from './past';
import { plainText } from './same';

/** Books that the reader said by hand, one by one. They are in the statistics and among the finished books, and not shown as a history. */
export const SAID = 'said';

/** Postgres takes at most 65,535 values in one question. */
const AT_ONCE = 5000;

export interface PastRow extends Past {
  id: number;
  counts: boolean;
  workId: number | null;
  maybeId: number | null;
  settled: boolean;
}

export interface Wish {
  group?: HistoryGroup;
  text?: string;
  order: HistoryOrder;
  skip: number;
}

/** What is to be said of a book at once. */
export type PastChange = Partial<Pick<PastRow, 'counts' | 'workId' | 'maybeId' | 'settled' | 'finishedOn' | 'stars' | 'forChildren'>>;

const GROUP = sql<HistoryGroup>`case when ${pastBooks.forChildren} then 'Children' when ${pastBooks.finished} or ${pastBooks.stars} is not null then 'Read'
  when ${pastBooks.opened} then 'Started' else 'Unopened' end`;
/** How long it was read here, or else what the history says. */
const MINUTES = sql<
  number | null
>`coalesce((select round(sum(s.millis) / 60000.0)::int from ${pastSittings} s where s.past_id = ${pastBooks.id}), ${pastBooks.minutes})`;
const COUNTING = sql<number>`(count(${pastBooks.id}) filter (where ${pastBooks.counts}))::int`;
const BOOKS = sql<number>`count(${pastBooks.id})::int`;
/** The work that this one turned out to be, if it did. */
const REAL = sql<number | null>`(select coalesce(w.same_as, w.id) from ${works} w where w.id = ${pastBooks.workId})`;
/** Whether a site or a library knows the work. */
const isKnown = (id: SQL) => sql<boolean>`exists (select 1 from ${works} r where r.id = ${id} and (r.known or exists (
  select 1 from ${libraryWorks} l where l.work_id = r.id or l.work_id in (select o.id from ${works} o where o.same_as = r.id))))`;

/** The histories that readers brought, and the books in them. */
@Injectable()
export class HistoryRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** The last one first. */
  async all(userId: number, which?: { id?: number; format?: string }): Promise<(BroughtHistory & { buys: boolean })[]> {
    const rows = await this.db
      .select({ history: histories, books: BOOKS, counting: COUNTING })
      .from(histories)
      .leftJoin(pastBooks, eq(pastBooks.historyId, histories.id))
      .where(
        and(
          eq(histories.userId, userId),
          which?.id === undefined ? undefined : eq(histories.id, which.id),
          which?.format === undefined ? sql`${histories.format} <> ${SAID}` : eq(histories.format, which.format),
        ),
      )
      .groupBy(histories.id)
      .orderBy(desc(histories.at), desc(histories.id));
    return rows.map(({ history: { id, format, name, buys, at, done }, books, counting }) => ({
      ...{ id, format, name, buys, at: at.getTime(), isDone: done, books, counting },
    }));
  }

  async groups(historyId: number): Promise<{ group: HistoryGroup; books: number; counting: number }[]> {
    return this.db
      .select({ group: GROUP, books: BOOKS, counting: COUNTING })
      .from(pastBooks)
      .where(eq(pastBooks.historyId, historyId))
      .groupBy(GROUP);
  }

  async page(historyId: number, { group, text, order, skip }: Wish, most: number) {
    const words = plainText(text ?? '')
      .split(' ')
      .filter(Boolean);
    const where = and(
      eq(pastBooks.historyId, historyId),
      group && sql`${GROUP} = ${group}`,
      // `same` has every word of the title and the author, plain.
      ...words.map((word) => sql`${pastBooks.same} like ${`%${word}%`}`),
    );
    const by = {
      date: sql`coalesce(${pastBooks.finishedOn}, ${pastBooks.startedOn}) desc nulls last`,
      title: sql`${pastBooks.title}`,
      author: sql`${pastBooks.author}`,
      time: sql`${MINUTES} desc nulls last`,
    }[order];
    const rows = await this.db
      .select({ book: pastBooks, group: GROUP, minutes: MINUTES, workId: REAL })
      .from(pastBooks)
      .where(where)
      .orderBy(by, pastBooks.title, pastBooks.id)
      .limit(most)
      .offset(skip);
    const [{ count }] = await this.db.select({ count: BOOKS }).from(pastBooks).where(where);
    return { rows: rows.map(({ book, ...more }) => ({ ...book, ...more })), count };
  }

  /** All books of a history with their sittings, as a newer file is compared with them. */
  async kept(historyId: number): Promise<Kept[]> {
    const rows = await this.db.select().from(pastBooks).where(eq(pastBooks.historyId, historyId)).orderBy(pastBooks.id);
    const sittings = await this.db
      .select({ sitting: pastSittings })
      .from(pastSittings)
      .innerJoin(pastBooks, eq(pastBooks.id, pastSittings.pastId))
      .where(eq(pastBooks.historyId, historyId));
    const of = grouped(sittings, ({ sitting }) => sitting.pastId);
    return rows.map(({ id, counts, ...past }) => ({ past, counts, sittings: (of.get(id) ?? []).map(({ sitting }) => sitting) }));
  }

  /** Writes a history as it is now. Gives its id. */
  async save(
    history: { id?: number; userId: number; format: string; name: string; buys: boolean },
    books: readonly Kept[],
    gone: readonly string[] = [],
  ) {
    return this.db.transaction(async (tx) => {
      const { id: there, ...told } = history;
      const now = { ...told, at: new Date() };
      const [{ id }] = there
        ? await tx.update(histories).set(now).where(eq(histories.id, there)).returning({ id: histories.id })
        : await tx.insert(histories).values(now).returning({ id: histories.id });
      for (const some of chunks(gone)) await tx.delete(pastBooks).where(and(eq(pastBooks.historyId, id), inArray(pastBooks.same, some)));
      const ids = await this.write(tx, id, books);
      // Only of these: a smaller file says nothing of the others.
      await tx.delete(pastSittings).where(isAmong(pastSittings.pastId, [...ids.values()]));
      const sittings = books.flatMap(({ past, sittings: all }) => all.map((each) => ({ ...sittingOf(each), pastId: ids.get(past.same)! })));
      for (const some of chunks(sittings)) await tx.insert(pastSittings).values(some).onConflictDoNothing();
      return id;
    });
  }

  private async write(tx: Tx, historyId: number, books: readonly Kept[]): Promise<Map<string, number>> {
    const ids = new Map<string, number>();
    for (const some of chunks(books, 2000)) {
      const rows = await tx
        .insert(pastBooks)
        .values(some.map(({ past, counts }) => ({ ...fieldsOf(past), counts, historyId })))
        .onConflictDoUpdate({
          target: [pastBooks.historyId, pastBooks.same],
          set: Object.fromEntries(CHANGING.map((field) => [field, sql`excluded.${sql.identifier(pastBooks[field].name)}`])),
        })
        .returning({ id: pastBooks.id, same: pastBooks.same });
      for (const { id, same } of rows) ids.set(same, id);
    }
    return ids;
  }

  /** Those of which nobody has said yet which book they are, or whose work was deleted. */
  async unlinked(historyId: number): Promise<PastRow[]> {
    return this.db
      .select()
      .from(pastBooks)
      .where(and(eq(pastBooks.historyId, historyId), sql`${pastBooks.workId} is null`))
      .orderBy(pastBooks.id);
  }

  /** Those of which only the name is known, and the reader hasn't said more. */
  async unknown(historyId: number): Promise<PastRow[]> {
    return this.db
      .select()
      .from(pastBooks)
      .where(and(eq(pastBooks.historyId, historyId), sql`not ${pastBooks.settled}`, sql`not ${isKnown(REAL)}`))
      .orderBy(pastBooks.id);
  }

  /** Which works they are, and which they may be. */
  async link(books: readonly { id: number; workId?: number | null; maybeId?: number | null }[]): Promise<void> {
    for (const some of chunks(books))
      await this.db.execute(sql`
        update ${pastBooks} p set work_id = coalesce(v.work, p.work_id), maybe_id = v.maybe
        from (values ${sql.join(
          some.map(({ id, workId, maybeId }) => sql`(${id}::int, ${workId ?? null}::int, ${maybeId ?? null}::int)`),
          sql`, `,
        )}) v(id, work, maybe) where p.id = v.id`);
  }

  /**
   * What the reader says of this book, in each of their histories that has it as read. When it is another work than was
   * thought, the others of that work are still right. Whether there is such a book of theirs.
   */
  async correct(userId: number, book: number, change: PastChange): Promise<boolean> {
    const real = (work: string) => sql`(select coalesce(w.same_as, w.id) from ${works} w where w.id = ${sql.raw(work)})`;
    const isSame = change.workId ? sql`b.same = a.same` : sql`(b.same = a.same or ${real('b.work_id')} = ${real('a.work_id')})`;
    const same = sql`(
      select b.id from ${pastBooks} a join ${histories} h on h.id = a.history_id
        join ${histories} i on i.user_id = h.user_id join ${pastBooks} b on b.history_id = i.id
      where a.id = ${book} and h.user_id = ${userId}
        and (b.id = a.id or b.finished and ${isSame}))`;
    const { rowCount } = await this.db
      .update(pastBooks)
      .set(change)
      .where(sql`${pastBooks.id} in ${same}`);
    return (rowCount ?? 0) > 0;
  }

  async called(historyId: number, same: string): Promise<number> {
    const [row] = await this.db
      .select({ id: pastBooks.id })
      .from(pastBooks)
      .where(and(eq(pastBooks.historyId, historyId), eq(pastBooks.same, same)));
    return row.id;
  }

  /** Of those that count: which books the server knows, isn't sure of, or has only the name of. */
  async outcome(historyId: number) {
    const [known, unsure] = [isKnown(REAL), sql`(${pastBooks.maybeId} is not null and not ${pastBooks.settled})`];
    const number = (which: SQL) => sql<number>`(count(*) filter (where ${which}))::int`;
    const rows = this.db.$with('rows').as(
      this.db
        .select({
          finished: pastBooks.finished,
          first: sql`least(${pastBooks.finishedOn}, ${pastBooks.startedOn})`.as('first'),
          ...{ known: known.as('known'), unsure: unsure.as('unsure') },
        })
        .from(pastBooks)
        .where(and(eq(pastBooks.historyId, historyId), pastBooks.counts)),
    );
    const [found] = await this.db
      .with(rows)
      .select({
        ...{ finished: number(sql`${rows.finished}`), found: number(sql`known`), unsure: number(sql`not known and unsure`) },
        ...{ unknown: number(sql`not known and not unsure`), since: sql<number | null>`extract(year from min(first))::int` },
      })
      .from(rows);
    const [time] = await this.db
      .select({
        millis: sql<number>`coalesce(sum(${pastSittings.millis}), 0)::float8`,
        since: sql<number | null>`extract(year from to_timestamp(min(${pastSittings.startedAt}) / 1000))::int`,
      })
      .from(pastSittings)
      .innerJoin(pastBooks, eq(pastBooks.id, pastSittings.pastId))
      .where(and(eq(pastBooks.historyId, historyId), pastBooks.counts));
    const years = [found.since, time.since].flatMap((year) => year ?? []);
    return { ...found, hours: Math.round(time.millis / 3_600_000), since: years.length > 0 ? Math.min(...years) : undefined };
  }

  /** What the reader has to look at, the last read first. */
  async unsure(historyId: number, most: number): Promise<PastRow[]> {
    return this.db
      .select()
      .from(pastBooks)
      .where(
        and(
          ...[eq(pastBooks.historyId, historyId), pastBooks.counts, sql`${pastBooks.maybeId} is not null and not ${pastBooks.settled}`],
          sql`not ${isKnown(REAL)}`,
        ),
      )
      .orderBy(sql`${pastBooks.finishedOn} desc nulls last`, pastBooks.id)
      .limit(most);
  }

  /** The books of a history that the reader means: these, or a group, or all. */
  async change(historyId: number, which: { books?: readonly number[]; group?: HistoryGroup }, change: PastChange): Promise<number> {
    const { rowCount } = await this.db
      .update(pastBooks)
      .set(change)
      .where(
        and(
          eq(pastBooks.historyId, historyId),
          which.books && inArray(pastBooks.id, [...which.books]),
          which.group && sql`${GROUP} = ${which.group}`,
        ),
      );
    return rowCount ?? 0;
  }

  /** The works of what counts. */
  async counting(historyId: number): Promise<number[]> {
    const rows = await this.db
      .select({ id: pastBooks.workId })
      .from(pastBooks)
      .where(and(eq(pastBooks.historyId, historyId), pastBooks.counts));
    return rows.flatMap(({ id }) => id ?? []);
  }

  async use(historyId: number): Promise<void> {
    await this.db.update(histories).set({ done: true }).where(eq(histories.id, historyId));
  }

  async remove(historyId: number): Promise<void> {
    await this.db.delete(histories).where(eq(histories.id, historyId));
  }

  forgetDeleted(): Promise<void> {
    return forgetDeleted(this.db, histories, tastes);
  }
}

const CHANGING = [
  ...(['title', 'author', 'isbn', 'series', 'genres', 'startedOn', 'finishedOn', 'finished', 'opened', 'stars'] as const),
  ...(['minutes', 'forChildren', 'counts'] as const),
] as const;

/** Without what else is in the object. */
const fieldsOf = ({
  same,
  title,
  author,
  isbn,
  series,
  genres,
  startedOn,
  finishedOn,
  finished,
  opened,
  stars,
  minutes,
  forChildren,
}: Past): Past => ({
  ...{ same, title, author, isbn, series, genres, startedOn, finishedOn, finished, opened, stars, minutes, forChildren },
});
const sittingOf = ({ heard, startedAt, endedAt, millis }: FoundSitting) => ({ heard, startedAt, endedAt, millis: Math.round(millis) });

function chunks<T>(all: readonly T[], size = AT_ONCE): T[][] {
  return Array.from({ length: Math.ceil(all.length / size) }, (_, at) => all.slice(at * size, (at + 1) * size));
}
