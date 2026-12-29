import { Inject, Injectable } from '@nestjs/common';
import { and, asc, desc, eq, inArray, ne, type SQL } from 'drizzle-orm';

import type { WordCorrection } from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { withoutItsValues } from '../db/without-its-values';
import { corrections } from '../db/schema';
import { type Correct, correcting, type Correction, isSameWord, wordOf } from './correcting';

/** Whose [word] is said otherwise now, and in which book, or in all. */
export type Changed = (userId: number, word: string, book: string | null) => void;

/** What each reader wants to hear said otherwise. */
@Injectable()
export class CorrectionsService {
  private readonly listeners: Changed[] = [];

  constructor(@Inject(DB) private readonly db: Db) {}

  /** Whoever keeps sound made with the corrections of a reader has to know when they change. */
  onChange(listener: Changed): void {
    this.listeners.push(listener);
  }

  async list(userId: number): Promise<{ corrections: WordCorrection[] }> {
    const rows = await this.db.select().from(corrections).where(eq(corrections.userId, userId)).orderBy(asc(corrections.word), asc(corrections.id));
    return {
      corrections: rows.map(({ id, word, said, book, title }) => ({ id, word, said, ...(book ? { book } : {}), ...(title ? { title } : {}) })),
    };
  }

  /** What a voice is to do with the text of [book]. What is being tried goes before what was kept for the same word. */
  async of(userId: number, book?: string | null, tried?: Correction): Promise<Correct> {
    return correcting([...(tried ? [tried] : []), ...(await this.kept(userId, book))]);
  }

  /** How [word] is said in [book] until the reader wants it otherwise. */
  async now(userId: number, word: string, book?: string): Promise<string> {
    return (await this.kept(userId, book)).find((one) => isSameWord(one.word, word))?.said ?? word;
  }

  /** Without a book it is for all of them, also for those that had one of their own. */
  async set(userId: number, { word, said, book, title }: Correction & { book?: string; title?: string }): Promise<void> {
    const named = book && title ? { title } : {};
    await withoutItsValues(
      this.db
        .insert(corrections)
        .values({ userId, book: book ?? '', word: wordOf(word), said, ...named })
        .onConflictDoUpdate({ target: [corrections.userId, corrections.book, corrections.word], set: { said, ...named } }),
    );
    const own = and(eq(corrections.userId, userId), eq(corrections.word, wordOf(word)), ne(corrections.book, ''));
    if (!book) await this.db.delete(corrections).where(own);
    this.tell(userId, word, book ?? null);
  }

  async remove(userId: number, id: number): Promise<void> {
    const [gone] = await this.db
      .delete(corrections)
      .where(and(eq(corrections.userId, userId), eq(corrections.id, id)))
      .returning();
    if (gone) this.tell(userId, gone.word, gone.book || null);
  }

  @SystemCron('10 4 * * *')
  everyDay(): Promise<void> {
    return forgetDeleted(this.db, corrections);
  }

  /** Those for one book go before those for all. */
  private kept(userId: number, book?: string | null): Promise<Correction[]> {
    const mine: SQL = eq(corrections.userId, userId);
    return this.db
      .select({ word: corrections.word, said: corrections.said })
      .from(corrections)
      .where(and(mine, inArray(corrections.book, book ? [book, ''] : [''])))
      .orderBy(desc(corrections.book));
  }

  private tell(...what: Parameters<Changed>): void {
    for (const listener of this.listeners) listener(...what);
  }
}
