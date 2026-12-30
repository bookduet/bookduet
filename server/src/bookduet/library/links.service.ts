import { Injectable, Logger } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { WorksService } from '../works/works.service';
import { LibraryRepository } from './library.repository';

const AT_ONCE = 200;
/** For so long each minute, so that a large library is through in hours and the server has time for others. */
const BUDGET = 20_000;

/** Finds out which work each book of the libraries is, so that a list knows which of its books are the reader's. */
@Injectable()
export class LinksService {
  private readonly logger = new Logger(LinksService.name);
  private busy = false;

  constructor(
    private readonly repository: LibraryRepository,
    private readonly works: WorksService,
  ) {}

  @SystemCron('* * * * *')
  async everyMinute(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    const startedAt = Date.now();
    try {
      while (Date.now() - startedAt < BUDGET && (await this.some()) === AT_ONCE);
    } catch (error) {
      // Not its message: one from the database has titles in it.
      this.logger.warn(`[bookduet.links] [fail] errorClass=${error instanceof Error ? error.name : 'UnknownError'} - goes on in a minute`);
    } finally {
      this.busy = false;
    }
  }

  @SystemCron('20 4 * * *')
  everyNight(): Promise<void> {
    return this.repository.unlinkRenamed();
  }

  private async some(): Promise<number> {
    // By the clock that BookOrbit writes its changes with, and before they are read: one made meanwhile is seen the next time.
    const at = new Date();
    const books = await this.repository.unlinked(AT_ONCE);
    const works = await this.works.of(books.map(({ book }) => book));
    await this.repository.link(books.map(({ id, called }, index) => ({ bookId: id, workId: works[index]?.id ?? null, called, at })));
    return books.length;
  }
}
