import { isDeepStrictEqual } from 'node:util';

import { Injectable, Logger, NotFoundException, type OnModuleDestroy, ServiceUnavailableException } from '@nestjs/common';

import type { MadeBook, MadeText, WordsToCheck } from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { StressesService } from '../stresses/stresses.service';
import { LibraryTexts } from '../texts/library-texts.service';
import { having } from '../voices/correcting';
import { CorrectionsService } from '../voices/corrections.service';
import { CannotSay } from '../voices/engine';
import { placed, textOf, type Told } from '../voices/told';
import { VoicesService } from '../voices/voices.service';
import { VoicesSettings } from '../voices/voices.settings';
import type { AddDto, MakeDto, SettleDto } from './made.dto';
import { MadeRepository, type New, type Row } from './made.repository';
import { bookNameOf, keyOf } from './names';

/** By the clock of the server, from one hour to the other. */
const NIGHT = [1, 7];

/** So often may the engine be gone after the same sentence, before that sentence is to blame. */
const MOST_FAILURES = 3;

/** Whoever listens goes before it, where several sentences are read at once. */
type Making = Row & { ahead: boolean };

/** Reads whole books aloud ahead, one after the other, so that nobody waits for a sentence later. */
@Injectable()
export class MadeService implements OnModuleDestroy {
  private readonly logger = new Logger(MadeService.name);
  private making: number | null = null;
  private busy = false;
  private closed = false;
  /** Of each voice, the last sentence after which its engine was gone. */
  private readonly failing = new Map<string, { sentence: string; times: number }>();

  /** The sentences on their way before their turn. */
  private readonly begun = new Set<Promise<void>>();

  /** Sound is made or thrown away, one at a time: else what was counted could be gone. */
  private turn: Promise<unknown> = Promise.resolve();

  constructor(
    private readonly repository: MadeRepository,
    private readonly voices: VoicesService,
    private readonly chosen: VoicesSettings,
    private readonly corrections: CorrectionsService,
    private readonly library: LibraryTexts,
    private readonly stresses: StressesService,
  ) {
    corrections.onChange((...what) => void this.again(...what));
  }

  onModuleDestroy() {
    this.closed = true;
  }

  async list(userId: number): Promise<{ books: MadeBook[] }> {
    const rows = await this.repository.of(userId);
    const { onlyAtNight } = await this.chosen.get();
    const isDay = !this.isNight();
    const next = await this.next(this.making);
    return {
      books: rows.map(({ id, key, title, author, voice, atNight, state, chapters }) => ({
        key,
        title,
        author,
        voice,
        atNight: isDay && (atNight || onlyAtNight),
        ...(id === next?.id ? { isNext: true } : {}),
        ...(this.stresses.canAsk && this.voices.isStressed(voice) ? { hasWords: true } : {}),
        state: this.stateOf({ id, state }),
        chapters: chapters.map(({ title, sentences, made }) => ({ ...(title === null ? {} : { title }), sentences, made })),
      })),
    };
  }

  stateOf({ id, state }: Pick<Row, 'id' | 'state'>): MadeBook['state'] {
    return state === 'Waiting' && id === this.making ? 'Making' : state;
  }

  /** The sound of a chapter has gone from the sentence [first] on. It is made again, unless a reader has stopped the book. */
  lost(id: number, chapter: number, first: number): void {
    void this.alone(() => this.repository.lost(id, chapter, first, 'Waiting'))
      .then(() => this.everyMinute())
      .catch((error: unknown) => this.logger.warn(`[bookduet.made] [fail] errorClass=${nameOf(error)} - lost sound waits`));
  }

  /** As the app would ask for it, so that it is one and the same book on the phone. */
  async add(user: RequestUser, { bookId, voice, atNight }: AddDto): Promise<{ key: string }> {
    if (!(await this.voices.has(voice))) throw new NotFoundException('This server has no such voice');
    const { title, author, chapters } = await this.library.of(bookId, user);
    const key = keyOf(voice, chapters);
    await this.ask(user.id, key, { title, author, voice, atNight, chapters, book: bookNameOf(title, author) });
    return { key };
  }

  /** What is said in the chapter with this number, counted from 0. */
  async textOf(userId: number, key: string, number: number): Promise<MadeText> {
    const row = (await this.repository.of(userId)).find((one) => one.key === key);
    if (!row?.chapters[number]) throw new NotFoundException('There is no such chapter');
    const { sentences, paragraphs } = await this.repository.chapterOf(row.id, number);
    return { ...(row.book ? { book: row.book } : {}), sentences, ...(paragraphs ? { paragraphs } : {}) };
  }

  /** The words of a book that nobody is sure how to say, and those that a reader has settled. */
  async wordsOf(userId: number, key: string): Promise<WordsToCheck> {
    const row = (await this.repository.of(userId)).find((one) => one.key === key);
    if (!row) throw new NotFoundException('There is no such book');
    const all: WordsToCheck = { ...(row.book ? { book: row.book } : {}), settled: 0, words: [] };
    if (!this.voices.isStressed(row.voice)) return all;
    for (const chapter of row.chapters.keys()) {
      const texts = (await this.repository.textOf(row.id, chapter)).map((text) => text.normalize('NFC'));
      const { settled, words } = await this.stresses.unsure(texts);
      all.settled += settled;
      for (const [sentence, unsure] of words.entries())
        for (const { readings, ...word } of unsure)
          all.words.push({ chapter, sentence, text: texts[sentence], ...word, readings: readings.map((one) => one.said) });
    }
    return all;
  }

  /** For everybody who reads this sentence: how it is said is no matter of taste. */
  async settle(userId: number, key: string, { chapter, sentence, at, said }: SettleDto): Promise<void> {
    const row = (await this.repository.of(userId)).find((one) => one.key === key);
    const text = row && (await this.repository.textOf(row.id, chapter))[sentence];
    if (!row || !text || !(await this.stresses.settle(text, at, said))) throw new NotFoundException('There is no such word to settle');
    await this.alone(() => this.repository.lost(row.id, chapter, sentence, 'Waiting'));
    void this.everyMinute();
  }

  async ask(userId: number, key: string, { title, author, voice, atNight, chapters, book }: MakeDto): Promise<void> {
    if (!(await this.voices.has(voice))) throw new NotFoundException('This server has no such voice');
    const paragraphs = chapters.map(paragraphsIn);
    const asked = {
      ...{ userId, key, title: clean(title), author: clean(author), voice, atNight, book },
      chapters: chapters.map(({ title, sentences }) => ({ title: title ? clean(title) : null, sentences: sentences.length, made: 0 })),
      texts: chapters.map(({ sentences }) => sentences.map(clean)),
      paragraphs: paragraphs.some(Boolean) ? paragraphs : null,
    };
    /** An older app has asked for it and told less, or another file of it has other paragraphs. */
    const older = async () => {
      const before = (await this.repository.of(userId)).find((one) => one.key === key);
      if (!before || (book && before.book !== book)) return before;
      return asked.paragraphs && !isDeepStrictEqual(asked.paragraphs, await this.repository.paragraphsOf(before.id)) ? before : undefined;
    };
    if (await older()) {
      await this.alone(async () => {
        // It may have got further meanwhile.
        const before = await older();
        if (before) await this.tellMore(before, asked);
        await this.repository.ask(asked);
      });
    } else await this.repository.ask(asked);
    void this.everyMinute();
  }

  stop(userId: number, key: string): Promise<void> {
    return this.repository.stop(userId, key);
  }

  async goOn(userId: number, key: string): Promise<void> {
    const book = (await this.repository.of(userId)).find((one) => one.key === key);
    if (!book || !(await this.voices.has(book.voice))) throw new NotFoundException('There is no such book, or its voice is off');
    await this.repository.goOn(userId, key);
    void this.everyMinute();
  }

  /** Its sound goes too. What is listened to again is made again. */
  async remove(userId: number, key: string): Promise<void> {
    const gone = await this.repository.remove(userId, key);
    if (!gone) return;
    await this.alone(async () => {
      await Promise.all(this.begun);
      const told = gone.texts.flatMap((sentences, at) => placed(sentences, gone.paragraphs?.[at]));
      await this.voices.forget(gone.voice, told, await this.corrections.of(userId, gone.book));
      // The same book may be there twice, taken apart in another way, and share some of its sound.
      for (const one of await this.repository.all()) if (one.voice === gone.voice && one.title === gone.title) await this.tellMore(one, {});
    });
    void this.everyMinute();
  }

  /** Goes on with what waits: after a restart, at night, and when the engine is back. */
  @SystemCron('* * * * *')
  async everyMinute(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      do {
        const silent: string[] = [];
        for (let book = await this.next(); book; book = await this.next(null, silent)) {
          if (await this.isMade(book)) silent.length = 0;
          else silent.push(book.voice);
        }
        this.making = null;
        if (silent.length) return;
      } while (await this.lookAgain());
    } catch (error) {
      // Not its message: it may have a sentence of the book in it.
      if (!this.closed) this.logger.warn(`[bookduet.made] [fail] errorClass=${nameOf(error)} - goes on in a minute`);
    } finally {
      this.making = null;
      this.busy = false;
    }
  }

  @SystemCron('0 4 * * *')
  async everyDay(): Promise<void> {
    for (const { userId, key } of await this.repository.ofNobody()) await this.remove(userId, key);
  }

  isNight(now = new Date()): boolean {
    return now.getHours() >= NIGHT[0] && now.getHours() < NIGHT[1];
  }

  /** Asks about the words of ready books that nobody was asked about, because there was no judge then. True when there is something to make now. */
  private async lookAgain(): Promise<boolean> {
    if (!this.stresses.canAsk) return false;
    for (const book of await this.repository.unlooked()) {
      if (!(await this.mayMake(book.atNight))) continue;
      const isStressed = this.voices.isStressed(book.voice);
      const isWhole = !isStressed || (await this.isLookedAt(book));
      if (isWhole)
        await this.alone(async () => {
          if (isStressed) await this.changed(book);
          await this.repository.looked(book.id);
        });
      if (this.closed) return false;
      if (await this.next()) return true;
      if (!isWhole) return false;
    }
    return false;
  }

  /** False when it was interrupted. */
  private async isLookedAt({ id, chapters }: Row): Promise<boolean> {
    for (const at of chapters.keys()) {
      const text = await this.repository.textOf(id, at);
      const known = await this.stresses.known(text);
      for (const [number, sentence] of text.entries()) {
        if (known[number]) continue;
        if (this.closed || (await this.next()) || !(await this.stresses.ask(sentence))) return false;
      }
    }
    return true;
  }

  /** What is said otherwise than when it was made is made again, whoever asked about it first. */
  private async changed({ id, userId, voice, book, chapters }: Row): Promise<void> {
    const correct = await this.corrections.of(userId, book);
    for (const at of chapters.keys()) {
      const text = await this.repository.textOf(id, at);
      const changes = await this.stresses.known(text);
      const kept = await this.voices.kept(voice, await this.repository.toldIn(id, at), correct);
      const first = text.findIndex((_, number) => changes[number]?.length && !kept[number]);
      if (first >= 0) await this.repository.lost(id, at, first, 'Waiting');
    }
  }

  /** False when its voice is silent. Then it waits, and books for other voices don't. */
  private async isMade(book: Row): Promise<boolean> {
    this.making = book.id;
    try {
      await this.voices.answers(book.voice);
      await this.make(book);
      return true;
    } catch (error) {
      if (!(error instanceof ServiceUnavailableException)) throw error;
      if (!this.closed) this.logger.warn(`[bookduet.made] [wait] voice=${book.voice} - it is silent, and is asked again in a minute`);
      return false;
    }
  }

  /** The one to make now, or after the one with the id [now], with a voice that is not [silent]. */
  private async next(now: number | null = null, silent: string[] = []): Promise<Row | undefined> {
    if (this.closed || !(await this.voices.areOn()) || !(await this.mayMake(false))) return undefined;
    return this.repository.next(this.isNight(), now, silent);
  }

  /** Whether it is time for a book that is to be made [atNight], or for any. */
  private async mayMake(atNight: boolean): Promise<boolean> {
    return this.isNight() || !(atNight || (await this.chosen.get()).onlyAtNight);
  }

  private async make(row: Row): Promise<void> {
    const together = await this.voices.together(row.voice);
    const book = { ...row, ahead: together > 1 };
    for (const [at, { sentences, made }] of book.chapters.entries()) {
      if (made >= sentences) continue;
      const told = await this.repository.toldIn(book.id, at);
      /** Where what is read in one go begins, of all that was begun. */
      const firsts: number[] = [];
      let begun = made;
      for (let done = made; done < told.length; done++) {
        if (this.closed) return;
        for (; together > 1 && begun < told.length; begun++) {
          if (begun > made && !this.voices.isFirst(book.voice, told[begun])) continue;
          if (firsts.filter((first, number) => (firsts[number + 1] ?? begun) > done).length >= together) break;
          firsts.push(begun);
          this.begin(book, told[begun]);
        }
        // Before its turn, for which others wait too.
        await this.settled(book.voice, told[done]);
        const now = await this.alone(async () => {
          const said = await this.say(book, told[done]);
          return said && this.repository.made(book, at, done + 1, said === 'mute');
        });
        if (!now || !(await this.mayMake(now.atNight))) return;
      }
    }
    await this.repository.end(book.id);
  }

  /** Its sound is waiting, or on its way, when it is the turn of this [sentence]. What goes wrong here goes wrong then as well. */
  private begin(book: Making, sentence: Told): void {
    const sound = this.settled(book.voice, sentence)
      .then(() => this.spoken(book, sentence))
      .catch(() => undefined)
      .finally(() => this.begun.delete(sound));
    this.begun.add(sound);
  }

  /** Nobody waits for the [sentence], so there is time to ask about its words. */
  private async settled(voice: string, sentence: Told): Promise<void> {
    if (this.voices.isStressed(voice)) await this.stresses.ask(textOf(sentence));
  }

  private async spoken({ voice, userId, book, ahead }: Making, sentence: Told): Promise<void> {
    await this.voices.say(voice, sentence, await this.corrections.of(userId, book), ahead);
  }

  /** What is corrected in this book alone, or how long it pauses, isn't in its sound yet, or some of that is gone. */
  private async tellMore({ id, userId, voice, chapters, book: name }: Row, { book, paragraphs }: Pick<New, 'book' | 'paragraphs'>): Promise<void> {
    const correct = await this.corrections.of(userId, book ?? name);
    for (const [at, { made }] of chapters.entries()) {
      const before = await this.repository.chapterOf(id, at);
      const told = placed(before.sentences, paragraphs?.[at] ?? before.paragraphs);
      const first = (await this.voices.kept(voice, told.slice(0, made), correct)).indexOf(false);
      if (first >= 0) await this.repository.lost(id, at, first, 'Waiting');
    }
  }

  /** From the first sentence with [word] on: the others are found where they are. */
  private async again(userId: number, word: string, name: string | null): Promise<void> {
    const has = having(word);
    try {
      await this.alone(async () => {
        for (const { id, book, voice, chapters } of await this.repository.of(userId)) {
          if (name !== null && name !== book) continue;
          for (const [at, { made }] of chapters.entries()) {
            const told = await this.repository.toldIn(id, at);
            let first = told.slice(0, made).findIndex((one) => has(textOf(one)));
            while (first > 0 && !this.voices.isFirst(voice, told[first])) first--;
            if (first >= 0) await this.repository.lost(id, at, first, 'Waiting');
          }
        }
      });
    } catch (error) {
      // Not made ahead then: whoever listens still hears the word as it is to be said.
      this.logger.warn(`[bookduet.made] [fail] errorClass=${nameOf(error)} - a correction waits`);
    }
    void this.everyMinute();
  }

  /** Null when the voices are off, or there is no such voice any more: then the book stops. */
  private async say(book: Making, sentence: Told, isAgain = false): Promise<'said' | 'mute' | null> {
    try {
      await this.spoken(book, sentence);
    } catch (error) {
      if (error instanceof NotFoundException) {
        if (!this.voices.knows(book.voice)) await this.repository.stop(book.userId, book.key);
        return null;
      }
      // Throws when it is the engine that can say nothing any more.
      if (error instanceof CannotSay) {
        await this.voices.answers(book.voice);
        // It may have failed for another one that was read with it.
        if (!isAgain) return this.say(book, sentence, true);
      } else if (!(error instanceof ServiceUnavailableException && this.isToBlame(book.voice, textOf(sentence)))) throw error;
      // One sentence that the engine can't say mustn't keep the book, and all after it, waiting.
      this.logger.warn(`[bookduet.made] [skip] book=${book.id} - a sentence can't be said`);
      return 'mute';
    }
    return 'said';
  }

  /** The engine was there a moment ago. Has it gone after this [sentence] again and again? */
  private isToBlame(voice: string, sentence: string): boolean {
    const before = this.failing.get(voice);
    const times = before?.sentence === sentence ? before.times + 1 : 1;
    this.failing.set(voice, { sentence, times });
    return times >= MOST_FAILURES;
  }

  private alone<T>(what: () => Promise<T>): Promise<T> {
    const done = this.turn.then(what);
    this.turn = done.catch(() => undefined);
    return done;
  }
}

const nameOf = (error: unknown): string => (error instanceof Error ? error.name : 'UnknownError');

/** None when they can't be true. */
const paragraphsIn = ({ sentences, paragraphs }: MakeDto['chapters'][number]): number[] | null =>
  paragraphs?.reduce((sum, many) => sum + many, 0) === sentences.length ? paragraphs : null;

/** Postgres keeps no text with this character in it. */
const clean = (text: string) => text.replaceAll('\0', ' ');
