import { Injectable, Logger } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { Library } from '../advice/messages';
import { InfoService } from '../info/info.service';
import { WorksService } from '../works/works.service';
import { LibraryRepository } from './library.repository';

/** A polite pace for a small site: a book every four seconds. */
const IN_A_DAY = 20_000;
const IN_A_MINUTE = Math.ceil(IN_A_DAY / (24 * 60));

/** Looks up the ratings of every book in the libraries, a few each minute, so that lists have them before anyone looks. */
@Injectable()
export class LibraryService {
  private readonly logger = new Logger(LibraryService.name);
  private busy = false;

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
    const failed: number[] = [];
    let answered = false;
    for (const [at, { id }] of books.entries()) {
      const work = works[at];
      const went = work ? await this.info.ahead(work, used) : 'known';
      if (went === 'closed') return;
      answered ||= went === 'asked';
      if (went === 'failed') failed.push(id);
      else await this.repository.done([id]);
    }
    // A site that answers others breaks over these books themselves. When it answers nobody, they wait for a better time.
    if (answered) await this.repository.done(failed);
  }
}
