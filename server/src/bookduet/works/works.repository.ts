import { Inject, Injectable } from '@nestjs/common';
import { and, arrayOverlaps, asc, count, desc, eq, inArray, sql, type SQL, type SQLWrapper } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import { isAmong } from '../db/among';
import type { Db, Tx } from '../db/db';
import { authorNames, authors, facts, isbns, narrations, workIds, workNames, works } from '../db/schema';
import { authorKey, authorSound, tellingWords, titleKey, type Name, type SoughtWord } from './names';
import type { Author, Work } from './work';

/** One title of one work, with every spelling of who wrote it: first the one that came with the title. */
export interface Candidate {
  workId: number;
  key: string;
  known: boolean;
  title: string;
  authors: string[];
}

const CANDIDATE = {
  workId: workNames.workId,
  key: workNames.key,
  title: workNames.title,
  author: workNames.author,
  known: works.known,
  spellings: sql<string[] | null>`(select array_agg(a.name) from ${authorNames} a where a.author_id = ${works.authorId})`,
};

const candidateOf = ({ author, spellings, ...row }: Omit<Candidate, 'authors'> & { author: string; spellings: string[] | null }): Candidate => ({
  ...row,
  authors: [author, ...(spellings ?? [])],
});

export type NewWork = typeof works.$inferInsert;

const escaped = (word: string) => word.replace(/[\\%_]/g, '\\$&');
/** Whether a name has this word. [key] is that name's key. */
const has = ({ key: sought, typed }: SoughtWord, key: SQLWrapper, name: SQLWrapper) => {
  const alike = sql`${key} like ${`%${escaped(sought)}%`}`;
  if (typed === undefined) return alike;
  // What was typed can't be compared with other letters or accents: there it has to be a whole word of the key.
  const comparable = /^[a-z\d]+$/.test(typed) ? sql`${name} !~ '[^[:ascii:]]'` : sql`false`;
  const whole = sql`(not ${comparable} and ${sought} = any (string_to_array(${key}, ' ')))`;
  return sql`(${alike} and (${name} ~* ${`\\m${typed}`} or ${whole}))`;
};

/** How many read or rated a work, on the site where most did. */
const readersOf = sql`(select max(coalesce(f.readers, f.ratings)) from ${facts} f where f.work_id = ${works.id})`;

@Injectable()
export class WorksRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  /** One at a time across the server, so that two readers with the same new book make one work of it. */
  alone<T>(run: (tx: Tx) => Promise<T>): Promise<T> {
    return this.db.transaction(async (tx) => {
      await tx.execute(sql`select pg_advisory_xact_lock(hashtext('bookduet.works'))`);
      return run(tx);
    });
  }

  /** The works with these ids, by the id that was asked: one that turned out to be another gives that other. */
  async byId(ids: readonly number[], db: Tx = this.db): Promise<Map<number, Work>> {
    if (ids.length === 0) return new Map();
    const asked = await db.select({ id: works.id, sameAs: works.sameAs }).from(works).where(isAmong(works.id, ids));
    const real = [...new Set(asked.map((row) => row.sameAs ?? row.id))];
    if (real.length === 0) return new Map();
    // One after the other, as a transaction has only one connection.
    const rows = await db.select().from(works).where(isAmong(works.id, real));
    const names = await db.select().from(workNames).where(isAmong(workNames.workId, real));
    const numbers = await db.select().from(isbns).where(isAmong(isbns.workId, real));
    const sites = await db.select().from(workIds).where(isAmong(workIds.workId, real));
    const [namesOf, isbnsOf, idsOf] = [grouped(names), grouped(numbers), grouped(sites)];
    const found = new Map(
      rows.map((row): [number, Work] => [
        row.id,
        {
          ...row,
          names: namesOf.get(row.id) ?? [],
          isbns: (isbnsOf.get(row.id) ?? []).map((each) => each.isbn),
          ids: idsOf.get(row.id) ?? [],
        },
      ]),
    );
    return new Map(asked.flatMap((row) => (found.has(row.sameAs ?? row.id) ? [[row.id, found.get(row.sameAs ?? row.id)!]] : [])));
  }

  /** Without the books themselves: the ids of the works these ids stand for. */
  async realIds(ids: readonly number[]): Promise<number[]> {
    if (ids.length === 0) return [];
    const rows = await this.db
      .select({ id: sql<number>`coalesce(${works.sameAs}, ${works.id})` })
      .from(works)
      .where(inArray(works.id, [...ids]));
    return rows.map((row) => row.id);
  }

  /** By the number: every title of the work that has it. */
  async withIsbns(numbers: readonly string[], db: Tx = this.db): Promise<Candidate[]> {
    if (numbers.length === 0) return [];
    const rows = await db
      .select({ ...CANDIDATE, key: isbns.isbn })
      .from(isbns)
      .innerJoin(works, eq(works.id, isbns.workId))
      .innerJoin(workNames, eq(workNames.workId, works.id))
      .where(inArray(isbns.isbn, [...new Set(numbers)]));
    return rows.map(candidateOf);
  }

  async bySiteId(source: string, id: string, db: Tx = this.db): Promise<number | null> {
    const [row] = await db
      .select()
      .from(workIds)
      .where(and(eq(workIds.source, source), eq(workIds.id, id)));
    return row?.workId ?? null;
  }

  async withTitles(keys: readonly string[], db: Tx = this.db): Promise<Candidate[]> {
    if (keys.length === 0) return [];
    const rows = await db
      .select(CANDIDATE)
      .from(workNames)
      .innerJoin(works, eq(works.id, workNames.workId))
      .where(inArray(workNames.key, [...new Set(keys)]))
      // What a site knows before what only a file says, then the oldest.
      .orderBy(desc(works.known), asc(works.id));
    return rows.map(candidateOf);
  }

  async create(work: NewWork, db: Tx = this.db): Promise<number> {
    const [row] = await db.insert(works).values(work).returning({ id: works.id });
    return row.id;
  }

  async change(id: number, change: Partial<NewWork>, db: Tx = this.db): Promise<void> {
    if (Object.keys(change).length > 0) await db.update(works).set(change).where(eq(works.id, id));
  }

  async addNames(workId: number, names: readonly Name[], db: Tx = this.db): Promise<void> {
    const rows = names.map((name) => ({ workId, key: titleKey(name.title), ...name })).filter((row) => row.key);
    if (rows.length > 0) await db.insert(workNames).values(rows).onConflictDoNothing();
  }

  async addIsbns(workId: number, numbers: readonly string[], db: Tx = this.db): Promise<void> {
    if (numbers.length > 0)
      await db
        .insert(isbns)
        .values(numbers.map((isbn) => ({ isbn, workId })))
        .onConflictDoNothing();
  }

  async addSiteId(workId: number, source: string, id: string, db: Tx = this.db): Promise<void> {
    await db.insert(workIds).values({ workId, source, id }).onConflictDoNothing();
  }

  /** Makes one work of two, of which nothing known is lost. The key of the one that goes keeps working. */
  async merge(keep: number, gone: number, db: Tx): Promise<void> {
    // That a site didn't find the one says nothing when it knows the other.
    await db.execute(sql`
      delete from ${facts} k using ${facts} g where k.work_id = ${keep} and g.work_id = ${gone} and g.source = k.source and g.country = k.country
        and k.value is null and (g.value is not null or (k.readers is null and g.readers is not null))`);
    const both = (column: string) => sql`array(select distinct unnest(k.${sql.identifier(column)} || g.${sql.identifier(column)}))`;
    const either = (column: string) => sql`${sql.identifier(column)} = coalesce(k.${sql.identifier(column)}, g.${sql.identifier(column)})`;
    // What only a file says of a title gives way to what a site does.
    const better = (column: string) => sql`case when g.known and not k.known then g.${sql.identifier(column)} else k.${sql.identifier(column)} end`;
    await db.execute(sql`
      update ${works} k set known = k.known or g.known, title = ${better('title')}, author = ${better('author')},
        ${sql.join(['author_id', 'language', 'year', 'number', 'pages', 'cover', 'minutes', 'alike'].map(either), sql`, `)},
        languages = ${both('languages')}, genres = (k.genres || array(select g1 from unnest(g.genres) g1 where g1 <> all (k.genres)))[1:5],
        series = g.series || k.series, series_keys = ${both('series_keys')}, texts = g.texts || k.texts, audio = k.audio or g.audio
      from ${works} g where k.id = ${keep} and g.id = ${gone}`);
    for (const [table, ...same] of [
      [workNames, 'key'],
      [isbns],
      [workIds],
      [facts, 'source', 'country'],
      [narrations, 'source', 'country', 'id'],
    ] as const) {
      // What both have stays as the kept one has it.
      const clash = same.map((column) => sql` and k.${sql.identifier(column)} = t.${sql.identifier(column)}`);
      const free = same.length > 0 ? sql`and not exists (select 1 from ${table} k where k.work_id = ${keep}${sql.join(clash)})` : sql``;
      await db.execute(sql`update ${table} t set work_id = ${keep} where t.work_id = ${gone} ${free}`);
      await db.execute(sql`delete from ${table} t where t.work_id = ${gone}`);
    }
    await db.update(works).set({ sameAs: keep }).where(eq(works.sameAs, gone));
    await db.update(works).set({ sameAs: keep, known: false }).where(eq(works.id, gone));
  }

  /** The author with this name. Names written in several ways, or in two scripts, become one author. */
  async author(names: readonly string[], alsoWritten: readonly string[], db: Tx): Promise<number | null> {
    const spelt = new Map(names.map((name) => [authorKey(name), name]));
    // An initial and a surname, or a surname alone, could be anybody.
    const full = (name: string) => authorKey(name).includes(' ');
    const sure = [...spelt].filter(([key, name]) => key && (full(name) || !names.some(full)));
    if (sure.length === 0) return null;
    const there = await db
      .select()
      .from(authorNames)
      .where(
        inArray(
          authorNames.key,
          sure.map(([key]) => key),
        ),
      );
    const ids = [...new Set(there.map((row) => row.authorId))].sort((a, b) => a - b);
    const id = ids[0] ?? (await db.insert(authors).values({ name: sure[0][1] }).returning({ id: authors.id }))[0].id;
    for (const other of ids.slice(1)) {
      await db.update(works).set({ authorId: id }).where(eq(works.authorId, other));
      await db.update(authorNames).set({ authorId: id }).where(eq(authorNames.authorId, other));
      await db.delete(authors).where(eq(authors.id, other));
    }
    const also = new Map(alsoWritten.filter(full).map((name) => [authorKey(name), name]));
    const rows = [...new Map([...also, ...sure])].map(([key, name]) => ({ key, name, authorId: id, sound: authorSound(name) }));
    await db.insert(authorNames).values(rows).onConflictDoNothing();
    return id;
  }

  /** Works with all these words in a title, in a title and its author's name, or by this author; what most people read first. */
  async search(words: readonly SoughtWord[], byAuthors: readonly number[], languages: readonly string[], most: number): Promise<number[]> {
    if (words.length === 0) return [];
    const titled = sql`select distinct n.work_id as id from ${workNames} n where ${sql.join(
      words.map((word) => has(word, sql`n.key`, sql`n.title`)),
      sql` and `,
    )}`;
    // A name counts only as a whole word: "of" is in many surnames.
    const keys = words.map((word) => word.key);
    const telling = tellingWords(keys);
    const both =
      telling.length > 1
        ? sql`union select n.work_id from ${authorNames} a join ${works} w on w.author_id = a.author_id join ${workNames} n on n.work_id = w.id
            where string_to_array(a.key, ' ') && ${sql.param(telling)}::text[] and ${sql.join(
              words
                .filter((word) => telling.includes(word.key))
                .map((word) => sql`(${has(word, sql`n.key`, sql`n.title`)} or ${word.key} = any (string_to_array(a.key, ' ')))`),
              sql` and `,
            )}`
        : sql``;
    const wrote = byAuthors.length > 0 ? sql`union select a.id from ${works} a where a.author_id in (${sql.join([...byAuthors], sql`, `)})` : sql``;
    const whole = sql`exists (select 1 from ${workNames} n where n.work_id = ${works.id} and n.key = ${keys.join(' ')})`;
    const rows = await this.db
      .select({ id: works.id })
      .from(works)
      // Joined: asked with "or", the database goes through all titles again for each work once they don't fit in its memory.
      .innerJoin(sql`(${titled} ${both} ${wrote}) as hit`, sql`hit.id = ${works.id}`)
      .where(and(works.known, readableIn(languages)))
      .orderBy(desc(whole), sql`${readersOf} desc nulls last`, asc(works.id))
      .limit(most);
    return rows.map((row) => row.id);
  }

  async byAuthors(authorIds: readonly number[], most: number): Promise<number[]> {
    if (authorIds.length === 0) return [];
    const rows = await this.db
      .select({ id: works.id })
      .from(works)
      .where(and(inArray(works.authorId, [...authorIds]), works.known))
      .orderBy(sql`${readersOf} desc nulls last`, asc(works.id))
      .limit(most);
    return rows.map((row) => row.id);
  }

  async inSeries(seriesKey: string, authorId: number | null): Promise<number[]> {
    const rows = await this.db
      .select({ id: works.id })
      .from(works)
      .where(and(sql`${works.seriesKeys} @> array[${seriesKey}]::text[]`, authorId === null ? undefined : eq(works.authorId, authorId), works.known))
      .orderBy(sql`${works.number} nulls last`, sql`${works.year} nulls last`, asc(works.id))
      .limit(200);
    return rows.map((row) => row.id);
  }

  /** Volumes of these series, whoever wrote them. [lastRead] has the number of the last one read of each: those nearest to it come first. */
  async volumes(lastRead: ReadonlyMap<string, number>, most: number): Promise<number[]> {
    if (lastRead.size === 0) return [];
    const last = sql`coalesce((${JSON.stringify(Object.fromEntries(lastRead))}::jsonb ->> key)::real, 0)`;
    const away = sql`(select min(abs(${works.number} - ${last})) from unnest(${works.seriesKeys}) key)`;
    const rows = await this.db
      .select({ id: works.id })
      .from(works)
      .where(and(arrayOverlaps(works.seriesKeys, [...lastRead.keys()]), works.known))
      .orderBy(away, works.id)
      .limit(most);
    return rows.map((row) => row.id);
  }

  async authorNamed(name: string): Promise<number | null> {
    const [row] = await this.db
      .select()
      .from(authorNames)
      .where(eq(authorNames.key, authorKey(name)));
    return row?.authorId ?? null;
  }

  /** The author of each of these names, by its key. */
  async authorsNamed(names: readonly string[]): Promise<Map<string, number>> {
    const keys = [...new Set(names.map(authorKey))].filter(Boolean);
    const rows = keys.length === 0 ? [] : await this.db.select().from(authorNames).where(inArray(authorNames.key, keys));
    return new Map(rows.map((row) => [row.key, row.authorId]));
  }

  /** Authors with all these words in a name, in the spelling that has them. */
  authorsWith(words: readonly SoughtWord[], most: number): Promise<Author[]> {
    return words.length === 0
      ? Promise.resolve([])
      : this.authorsWhere(
          and(...words.map((word) => has(word, authorNames.key, authorNames.name)))!,
          most,
          words.map((word) => word.key),
        );
  }

  authorsSounding(sound: string, most: number): Promise<Author[]> {
    // One sound says nothing: half of all names would fit.
    return sound.length < 2 ? Promise.resolve([]) : this.authorsWhere(eq(authorNames.sound, sound), most);
  }

  /** Those with the most books, but first those whose name has these [words] as they are. */
  private authorsWhere(which: SQL, most: number, words: readonly string[] = []): Promise<Author[]> {
    return this.db
      .select({ id: authorNames.authorId, name: authorNames.name, books: count() })
      .from(authorNames)
      .innerJoin(works, and(eq(works.authorId, authorNames.authorId), works.known))
      .where(which)
      .groupBy(authorNames.key)
      .orderBy(desc(sql`string_to_array(${authorNames.key}, ' ') @> ${sql.param(words)}::text[]`), desc(count()), sql`length(${authorNames.name})`)
      .limit(most);
  }
}

/** Books that can be read in one of these languages, or of which nobody says in which they can. */
export function readableIn(languages: readonly string[]): SQL | undefined {
  if (languages.length === 0) return undefined;
  return sql`(${arrayOverlaps(works.languages, [...languages])} or cardinality(${works.languages}) = 0)`;
}

function grouped<T extends { workId: number }>(rows: readonly T[]): Map<number, T[]> {
  const groups = new Map<number, T[]>();
  for (const row of rows) groups.set(row.workId, [...(groups.get(row.workId) ?? []), row]);
  return groups;
}
