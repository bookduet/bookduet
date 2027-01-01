import { createHash } from 'node:crypto';
import { setTimeout } from 'node:timers/promises';

import { Inject, Injectable } from '@nestjs/common';
import { eq, inArray } from 'drizzle-orm';

import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { stresses } from '../db/schema';
import { ruled } from './grammar';
import { Judge, Silent } from './judge';
import { type Change, type Doubt, doubtsIn, writtenLike } from './words';

/** When it takes longer, whoever listens hears what grammar settles, and the rest as the voice reads it by itself. The next time it is settled. */
const PATIENCE_MS = 2_000;
/** So many at once are looked up. */
const PART = 5_000;

type Told = (typeof stresses.$inferSelect)['told'];

/** A word that nobody was sure about, or that a reader has settled. */
export interface Unsure extends Doubt {
  said?: string;
}

/** Remembers how the Russian words with two readings are said, sentence by sentence. It is the same for every book and reader. */
@Injectable()
export class StressesService {
  private readonly asking = new Map<string, Promise<Change[] | null>>();

  constructor(
    @Inject(DB) private readonly db: Db,
    private readonly judge: Judge,
  ) {}

  get canAsk(): boolean {
    return this.judge.isSetUp;
  }

  /** For somebody who waits for [text]: only what is known soon. */
  async soon(text: string): Promise<Change[]> {
    return (await Promise.race([this.ask(text), setTimeout(PATIENCE_MS, null, { ref: false })])) ?? (await this.sofar([text]))[0];
  }

  /** What is said otherwise than written in [text]. Null when somebody has to be asked, and nobody could be. */
  ask(text: string): Promise<Change[] | null> {
    const key = keyOf(text);
    const told = this.asking.get(key) ?? this.find(text).finally(() => this.asking.delete(key));
    this.asking.set(key, told);
    return told;
  }

  /** The same without asking anybody. */
  async known(texts: string[]): Promise<(Change[] | null)[]> {
    return (await this.told(texts)).map(({ doubts, told, isWhole }) => (isWhole ? changesOf(doubts, told) : null));
  }

  /** And where somebody has still to be asked, what grammar settles. */
  async sofar(texts: string[]): Promise<Change[][]> {
    return (await this.told(texts)).map(({ doubts, told }) => changesOf(doubts, told));
  }

  /** Of each of [texts] only what grammar settles. */
  byGrammar(texts: string[]): Change[][] {
    return texts.map((text) => changesOf(...inGrammar(text.normalize('NFC'))));
  }

  /** What a reader may want to check in each of [texts], and how many words are settled without them. */
  async unsure(texts: string[]): Promise<{ settled: number; words: Unsure[][] }> {
    let settled = 0;
    const words = (await this.told(texts)).map(({ doubts, told, isWhole }) =>
      doubts.flatMap((doubt) => {
        const { said = null, byReader } = told.find(({ at }) => at === doubt.at) ?? {};
        if (said !== null && !byReader) settled++;
        return isWhole && (said === null || byReader) ? [{ ...doubt, ...(said === null ? {} : { said }) }] : [];
      }),
    );
    return { settled, words };
  }

  /** A reader says how the word at [at] is said. False when there is no such word, or it can't be said so. */
  async settle(text: string, at: number, said: string): Promise<boolean> {
    const [{ doubts, isWhole }] = await this.told([text]);
    if (!isWhole || !doubts.some((doubt) => doubt.at === at && doubt.readings.some((reading) => reading.said === said))) return false;
    await this.remember(text, (told) => [...told.filter((one) => one.at !== at), { at, said, byReader: true }]);
    return true;
  }

  /** Somebody else may settle another word of [text] now. */
  private async remember(text: string, more: (told: Told) => Told): Promise<void> {
    const sentence = keyOf(text);
    await this.db.transaction(async (db) => {
      await db.insert(stresses).values({ sentence, told: [] }).onConflictDoNothing();
      const isIt = eq(stresses.sentence, sentence);
      const [now] = await db.select().from(stresses).where(isIt).for('update');
      await db
        .update(stresses)
        .set({ told: more(now.told) })
        .where(isIt);
    });
  }

  private async find(text: string): Promise<Change[] | null> {
    const [{ doubts, told, isWhole }] = await this.told([text]);
    if (isWhole) return changesOf(doubts, told);
    if (!this.canAsk) return null;
    const answers: Told = [];
    try {
      for (const doubt of doubts)
        if (!told.some(({ at }) => at === doubt.at)) answers.push({ at: doubt.at, said: await this.judge.settle(text.normalize('NFC'), doubt) });
    } catch (error) {
      if (error instanceof Silent) return null;
      throw error;
    }
    await this.remember(text, (told) => [...told, ...answers.filter(({ at }) => !told.some((one) => one.at === at))]);
    // As everybody has it from now on: a reader may have settled a word meanwhile.
    return (await this.sofar([text]))[0];
  }

  /** Of each of [texts] its words with two readings, and what is [told] of them: all of it unless somebody has still to be asked. A reader knows best, then grammar. */
  private async told(texts: string[]): Promise<{ doubts: Doubt[]; told: Told; isWhole: boolean }[]> {
    const all = texts.map((text) => ({ key: keyOf(text), text: text.normalize('NFC'), doubts: doubtsIn(text.normalize('NFC')) }));
    const keys = [...new Set(all.filter(({ doubts }) => doubts.length).map(({ key }) => key))];
    const found = new Map<string, Told>();
    for (let from = 0; from < keys.length; from += PART) {
      const rows = await this.db
        .select()
        .from(stresses)
        .where(inArray(stresses.sentence, keys.slice(from, from + PART)));
      for (const { sentence, told } of rows) found.set(sentence, told);
    }
    return all.map(({ key, text, doubts }) => {
      const told = doubts.flatMap((doubt) => {
        const before = found.get(key)?.find(({ at }) => at === doubt.at);
        const said = before?.byReader ? null : ruled(text, doubt);
        if (said) return [{ at: doubt.at, said }];
        return before ? [before] : [];
      });
      return { doubts, told, isWhole: told.length === doubts.length };
    });
  }
}

const keyOf = (text: string): string => createHash('sha256').update(text.normalize('NFC')).digest('hex');

function inGrammar(text: string): [Doubt[], Told] {
  const doubts = doubtsIn(text);
  return [doubts, doubts.map((doubt) => ({ at: doubt.at, said: ruled(text, doubt) }))];
}

const changesOf = (doubts: Doubt[], told: Told): Change[] =>
  doubts.flatMap(({ at, word }) => {
    const said = told.find((one) => one.at === at)?.said;
    return said ? [{ at, word, said: writtenLike(word, said) }] : [];
  });
