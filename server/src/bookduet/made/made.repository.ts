import { Inject, Injectable } from '@nestjs/common';
import { and, asc, eq, getTableColumns, ne, notInArray, sql } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { isGone } from '../db/forget';
import { madeBooks } from '../db/schema';
import { withoutItsValues } from '../db/without-its-values';
import { placed, type Told } from '../voices/told';

const { texts, paragraphs, ...MOST } = getTableColumns(madeBooks);
const ABOUT = { ...MOST, paragraphsAre: sql<string | null>`md5(${paragraphs}::text)` };

const countOf = (chapter: number) => sql`(${madeBooks.chapters} -> ${chapter}::int ->> 'made')::int`;

/** All of a book but its text. Its paragraphs are told apart from others by a digest. */
export type Row = Omit<typeof madeBooks.$inferSelect, 'texts' | 'paragraphs'> & { paragraphsAre: string | null };
export type New = Pick<
  typeof madeBooks.$inferInsert,
  'userId' | 'key' | 'title' | 'author' | 'voice' | 'atNight' | 'chapters' | 'texts' | 'paragraphs' | 'book'
>;

@Injectable()
export class MadeRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  of(userId: number): Promise<Row[]> {
    return this.db.select(ABOUT).from(madeBooks).where(eq(madeBooks.userId, userId)).orderBy(asc(madeBooks.askedAt), asc(madeBooks.id));
  }

  /** What was made of it before stays made. */
  async ask(book: New): Promise<void> {
    await withoutItsValues(
      this.db
        .insert(madeBooks)
        .values({ ...book, state: 'Waiting' })
        .onConflictDoUpdate({
          target: [madeBooks.userId, madeBooks.key],
          set: {
            ...{ title: book.title, author: book.author, atNight: book.atNight, state: 'Waiting' as const },
            ...(book.book ? { book: book.book } : {}),
            ...(book.paragraphs ? { paragraphs: book.paragraphs } : {}),
          },
        }),
    );
  }

  async stop(userId: number, key: string): Promise<void> {
    await this.db
      .update(madeBooks)
      .set({ state: 'Stopped' })
      .where(and(this.is(userId, key), eq(madeBooks.state, 'Waiting')));
  }

  async goOn(userId: number, key: string): Promise<void> {
    await this.db
      .update(madeBooks)
      .set({ state: 'Waiting' })
      .where(and(this.is(userId, key), eq(madeBooks.state, 'Stopped')));
  }

  /** Gives its voice and text, unless somebody else still has the same one. */
  async remove(
    userId: number,
    key: string,
  ): Promise<Pick<typeof madeBooks.$inferSelect, 'title' | 'voice' | 'texts' | 'paragraphs' | 'book'> | null> {
    const [gone] = await this.db
      .delete(madeBooks)
      .where(this.is(userId, key))
      .returning({ title: madeBooks.title, voice: madeBooks.voice, texts, paragraphs, book: madeBooks.book });
    const [same] = await this.db.select({ id: madeBooks.id }).from(madeBooks).where(eq(madeBooks.key, key)).limit(1);
    return gone && !same ? gone : null;
  }

  /** The one that waits longest, but not the one with the id [but], nor one for a voice that is [silent]. */
  async next(isNight: boolean, but: number | null, silent: string[]): Promise<Row | undefined> {
    const [row] = await this.db
      .select(ABOUT)
      .from(madeBooks)
      .where(
        and(
          eq(madeBooks.state, 'Waiting'),
          isNight ? undefined : eq(madeBooks.atNight, false),
          but === null ? undefined : ne(madeBooks.id, but),
          notInArray(madeBooks.voice, silent),
        ),
      )
      .orderBy(asc(madeBooks.askedAt), asc(madeBooks.id))
      .limit(1);
    return row;
  }

  /** The sentences of a chapter. */
  async textOf(id: number, chapter: number): Promise<string[]> {
    return (await this.chapterOf(id, chapter)).sentences;
  }

  /** And how many of them each paragraph has, when the app has said so. */
  async chapterOf(id: number, chapter: number): Promise<{ sentences: string[]; paragraphs: number[] | null }> {
    const [row] = await this.db
      .select({
        sentences: sql<string[] | null>`${texts} -> ${chapter}::int`,
        // Where a chapter has none this is JSON's null, which comes as null too.
        paragraphs: sql<number[] | null>`${paragraphs} -> ${chapter}::int`,
      })
      .from(madeBooks)
      .where(eq(madeBooks.id, id));
    return { sentences: row?.sentences ?? [], paragraphs: row?.paragraphs ?? null };
  }

  /** How many letters each chapter has. */
  async lettersOf(id: number): Promise<number[]> {
    const letters = sql<number>`(select coalesce(sum(length(sentence)), 0)::int from jsonb_array_elements_text(chapter) sentence)`;
    const { rows } = await this.db.execute<{ letters: number }>(
      sql`select ${letters} as letters from ${madeBooks}, jsonb_array_elements(${texts}) with ordinality as all_chapters(chapter, number)
          where ${madeBooks.id} = ${id} order by number`,
    );
    return rows.map((row) => row.letters);
  }

  async paragraphsOf(id: number): Promise<(number[] | null)[] | null> {
    const [row] = await this.db.select({ paragraphs }).from(madeBooks).where(eq(madeBooks.id, id));
    return row?.paragraphs ?? null;
  }

  /** The sentences of a chapter with what is around them, as a voice is to read them. */
  async toldIn(id: number, chapter: number): Promise<Told[]> {
    const { sentences, paragraphs } = await this.chapterOf(id, chapter);
    return placed(sentences, paragraphs);
  }

  /** Counts one more of a book, that was said as it was then, or that nobody can say: then it [isMute]. Gives what the reader wants of the book by now: null when nobody waits for it, it has another name or other paragraphs now, or its sound was thrown away meanwhile. */
  async made(
    { id, book, paragraphsAre }: Pick<Row, 'id' | 'book' | 'paragraphsAre'>,
    chapter: number,
    sentences: number,
    isMute = false,
  ): Promise<{ atNight: boolean } | null> {
    const counted = sql`jsonb_set(${madeBooks.chapters}, array[${chapter}::text, 'made'], to_jsonb(${sentences}::int))`;
    const mute = sql`coalesce(${madeBooks.chapters} #> array[${chapter}::text, 'mute'], '[]') || to_jsonb(${sentences - 1}::int)`;
    const [now] = await this.db
      .update(madeBooks)
      .set({ chapters: isMute ? sql`jsonb_set(${counted}, array[${chapter}::text, 'mute'], ${mute})` : counted })
      .where(
        and(
          eq(madeBooks.id, id),
          eq(madeBooks.state, 'Waiting'),
          sql`${countOf(chapter)} = ${sentences - 1}`,
          sql`${madeBooks.book} is not distinct from ${book}::text`,
          sql`${ABOUT.paragraphsAre} is not distinct from ${paragraphsAre}::text`,
        ),
      )
      .returning({ atNight: madeBooks.atNight });
    return now ?? null;
  }

  /** It is ready when no sentence is missing. */
  async end(id: number): Promise<void> {
    const isWhole = sql`not jsonb_path_exists(${madeBooks.chapters}, '$[*] ? (@.made < @.sentences)')`;
    await this.db
      .update(madeBooks)
      .set({ state: 'Ready' })
      .where(and(eq(madeBooks.id, id), eq(madeBooks.state, 'Waiting'), isWhole));
  }

  /** Those that are ready, though nobody was asked about all their words. */
  unlooked(): Promise<Row[]> {
    return this.db
      .select(ABOUT)
      .from(madeBooks)
      .where(and(eq(madeBooks.state, 'Ready'), eq(madeBooks.looked, false)))
      .orderBy(asc(madeBooks.id));
  }

  async looked(id: number): Promise<void> {
    await this.db.update(madeBooks).set({ looked: true }).where(eq(madeBooks.id, id));
  }

  all(): Promise<Row[]> {
    return this.db.select(ABOUT).from(madeBooks);
  }

  /** Only the first [left] sentences of a chapter have their sound still. One that was ready is [then] in another state. */
  async lost(id: number, chapter: number, left: number, then: 'Stopped' | 'Waiting' = 'Stopped'): Promise<void> {
    const counted = sql`jsonb_set(${madeBooks.chapters}, array[${chapter}::text, 'made'], to_jsonb(${left}::int))`;
    const mute = sql`coalesce((select jsonb_agg(number) from jsonb_array_elements(${madeBooks.chapters} #> array[${chapter}::text, 'mute']) number where number::int < ${left}), '[]')`;
    await this.db
      .update(madeBooks)
      .set({
        chapters: sql`jsonb_set(${counted}, array[${chapter}::text, 'mute'], ${mute}, false)`,
        state: sql`case when ${madeBooks.state} = 'Ready' then ${then} else ${madeBooks.state} end`,
      })
      .where(and(eq(madeBooks.id, id), sql`${countOf(chapter)} > ${left}`));
  }

  /** Books of users that are gone. */
  ofNobody(): Promise<{ userId: number; key: string }[]> {
    return this.db.select({ userId: madeBooks.userId, key: madeBooks.key }).from(madeBooks).where(isGone(madeBooks.userId));
  }

  private is(userId: number, key: string) {
    return and(eq(madeBooks.userId, userId), eq(madeBooks.key, key));
  }
}
