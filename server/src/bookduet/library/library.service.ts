import { Injectable, Logger } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { Library } from '../advice/messages';
import { InfoService } from '../info/info.service';
import { WorksService } from '../works/works.service';
import { LibraryRepository } from './library.repository';

/** A polite pace for a small site: a book every four seconds. */
const IN_A_DAY = 20_000;
const IN_A_MINUTE = Math.ceil(IN_A_DAY / (24 * 60));
/** So often a site may break over a book, while it answers others, before the book is passed by. */
const MOST_FAILURES = 2;
/** The same when no other book is left to show that the site is well. They come an hour apart. */
const MOST_FAILURES_ALONE = 24;

/** Looks up the ratings of every book in the libraries, a few each minute, so that lists have them before anyone looks. */
@Injectable()
export class LibraryService {
  private readonly logger = new Logger(LibraryService.name);
  private busy = false;
  /** How often each book was no luck. */
  private readonly failures = new Map<number, number>();

  constructor(
    private readonly repository: LibraryRepository,
    private readonly works: WorksService,
    private readonly info: InfoService,
  ) {}

  async state(): Promise<Library> {
    const [on, { done, all }] = await Promise.all([this.repository.isOn(), this.repository.counts()]);
    return { on, done, all, daysLeft: Math.ceil((all - done) / IN_A_DAY) };
  }

  turn(on: boolean): Promise<void> {
    return this.repository.turn(on);
  }

  @SystemCron('* * * * *')
  async everyMinute(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      if (await this.repository.isOn()) await this.some();
    } catch (error) {
      // Not its message: one from the database has titles in it.
      this.logger.warn(`[bookduet.library] [fail] errorClass=${error instanceof Error ? error.name : 'UnknownError'} - goes on in a minute`);
    } finally {
      this.busy = false;
    }
  }

  private async some(): Promise<void> {
    const books = await this.repository.next(IN_A_MINUTE);
    if (books.length === 0) return;
    const works = await this.works.of(books.map(({ book }) => book));
    // Nobody's choices: only the sites that are on for everyone.
    const used = this.info.usedByNobody();
    let failed: number[] = [];
    for (const [at, { id }] of books.entries()) {
      const work = works[at];
      const went = work ? await this.info.ahead(work, used) : 'known';
      if (went === 'closed') return;
      if (went === 'waits') continue;
      if (went === 'failed') {
        this.failures.set(id, (this.failures.get(id) ?? 0) + 1);
        failed.push(id);
        await this.passBy([id], MOST_FAILURES_ALONE);
        continue;
      }
      // It answers this one, so it was no silence of the site that it had no answer for those before.
      if (went === 'asked') {
        await this.passBy(failed, MOST_FAILURES);
        failed = [];
      }
      this.failures.delete(id);
      await this.repository.done([id]);
    }
  }

  private async passBy(books: readonly number[], most: number): Promise<void> {
    const hopeless = books.filter((id) => (this.failures.get(id) ?? 0) >= most);
    for (const id of hopeless) this.failures.delete(id);
    await this.repository.done(hopeless);
  }
}
