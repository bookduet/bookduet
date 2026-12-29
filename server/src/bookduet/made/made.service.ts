import { Injectable, Logger, NotFoundException, type OnModuleDestroy, ServiceUnavailableException } from '@nestjs/common';

import type { MadeBook } from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { CannotSay } from '../voices/engine';
import { VoicesService } from '../voices/voices.service';
import { VoicesSettings } from '../voices/voices.settings';
import type { MakeDto } from './made.dto';
import { MadeRepository, type Row } from './made.repository';

/** By the clock of the server, from one hour to the other. */
const NIGHT = [1, 7];

/** So often may the engine be gone after the same sentence, before that sentence is to blame. */
const MOST_FAILURES = 3;

/** Reads whole books aloud ahead, one after the other, so that nobody waits for a sentence later. */
@Injectable()
export class MadeService implements OnModuleDestroy {
  private readonly logger = new Logger(MadeService.name);
  private making: number | null = null;
  private busy = false;
  private closed = false;
  private failing = { sentence: '', times: 0 };

  /** Sound is made or thrown away, one at a time: else what was counted could be gone. */
  private turn: Promise<unknown> = Promise.resolve();

  constructor(
    private readonly repository: MadeRepository,
    private readonly voices: VoicesService,
    private readonly chosen: VoicesSettings,
  ) {}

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
        state: state === 'Waiting' && id === this.making ? 'Making' : state,
        chapters: chapters.map(({ title, ...rest }) => ({ ...(title === null ? {} : { title }), ...rest })),
      })),
    };
  }

  async ask(userId: number, key: string, { title, author, voice, atNight, chapters }: MakeDto): Promise<void> {
    if (!(await this.voices.has(voice))) throw new NotFoundException('This server has no such voice');
    await this.repository.ask({
      ...{ userId, key, title: clean(title), author: clean(author), voice, atNight },
      chapters: chapters.map(({ title, sentences }) => ({ title: title ? clean(title) : null, sentences: sentences.length, made: 0 })),
      texts: chapters.map(({ sentences }) => sentences.map(clean)),
    });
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
    if (gone) await this.alone(() => this.voices.forget(gone.voice, gone.texts.flat()));
  }

  /** Goes on with what waits: after a restart, at night, and when the engine is back. */
  @SystemCron('* * * * *')
  async everyMinute(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      for (let book = await this.next(); book; book = await this.next()) {
        await this.voices.answers();
        await this.make(book);
      }
    } catch (error) {
      // Not its message: it may have a sentence of the book in it.
      if (!this.closed)
        this.logger.warn(`[bookduet.made] [fail] errorClass=${error instanceof Error ? error.name : 'UnknownError'} - goes on in a minute`);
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

  /** The one to make now, or after the one with the id [now]. */
  private async next(now: number | null = null): Promise<Row | undefined> {
    if (this.closed || !(await this.voices.areOn()) || !(await this.mayMake(false))) return undefined;
    return this.repository.next(this.isNight(), now);
  }

  /** Whether it is time for a book that is to be made [atNight], or for any. */
  private async mayMake(atNight: boolean): Promise<boolean> {
    return this.isNight() || !(atNight || (await this.chosen.get()).onlyAtNight);
  }

  private async make(book: Row): Promise<void> {
    this.making = book.id;
    for (const [at, { sentences, made }] of book.chapters.entries()) {
      if (made >= sentences) continue;
      const text = await this.repository.textOf(book.id, at);
      for (let done = made; done < text.length; done++) {
        if (this.closed) return;
        const now = await this.alone(async () => ((await this.say(book, text[done])) ? this.repository.made(book.id, at, done + 1) : null));
        if (!now || !(await this.mayMake(now.atNight))) return;
      }
    }
    await this.repository.end(book.id);
  }

  /** False when the voices are off, or there is no such voice any more: then the book stops. */
  private async say(book: Row, sentence: string): Promise<boolean> {
    try {
      await this.voices.say(book.voice, sentence);
    } catch (error) {
      if (error instanceof NotFoundException) {
        if (!this.voices.knows(book.voice)) await this.repository.stop(book.userId, book.key);
        return false;
      }
      if (!(error instanceof CannotSay || (error instanceof ServiceUnavailableException && this.isToBlame(sentence)))) throw error;
      // One sentence that the engine can't say mustn't keep the book, and all after it, waiting.
      this.logger.warn(`[bookduet.made] [skip] book=${book.id} - a sentence can't be said`);
    }
    return true;
  }

  /** The engine was there a moment ago. Has it gone after this [sentence] again and again? */
  private isToBlame(sentence: string): boolean {
    this.failing = { sentence, times: this.failing.sentence === sentence ? this.failing.times + 1 : 1 };
    return this.failing.times >= MOST_FAILURES;
  }

  private alone<T>(what: () => Promise<T>): Promise<T> {
    const done = this.turn.then(what);
    this.turn = done.catch(() => undefined);
    return done;
  }
}

/** Postgres keeps no text with this character in it. */
const clean = (text: string) => text.replaceAll('\0', ' ');
