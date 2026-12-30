import { Injectable, Logger } from '@nestjs/common';

import type { BookMark, ShownBook } from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { LibraryScopeService } from '../../common/library-scope/library-scope.service';
import type { RequestUser } from '../../common/types/request-user';
import type { Counted } from '../score/order';
import type { Owned } from './owned';
import { ShelfRepository } from './shelf.repository';

/** What a reader has of a work, and did with it. A book of the library goes by the name that it has there. */
export type OnShelf = Pick<ShownBook, 'bookId' | 'state' | 'mark'> & Partial<Pick<ShownBook, 'title' | 'author'>>;

/** Sites are asked all the time, so the scores change a little all the time. */
const SCORES_KEEP = 10 * 60_000;
/** For who doesn't look at them now. */
const UNSEEN_SCORES_KEEP = 60 * 60_000;
const READ = ['read', 'skimmed'];
const READING = ['reading', 'rereading', 'on_hold'];

/** Knows which of the books in a list are the reader's, and what was said of the others. */
@Injectable()
export class ShelfService {
  private readonly logger = new Logger(ShelfService.name);
  private readonly scoring = new Map<string, Promise<void>>();

  constructor(
    private readonly repository: ShelfRepository,
    private readonly scope: LibraryScopeService,
  ) {}

  async owned(user: RequestUser): Promise<Owned> {
    return { libraryIds: await this.scope.visibleIdsOrAll(user), contentFilters: user.contentFilters };
  }

  /** By the id of the work. Those that say nothing are left out. */
  async of(user: RequestUser, workIds: readonly number[]): Promise<Map<number, OnShelf>> {
    const owned = await this.owned(user);
    const [copies, marks, finished] = await Promise.all([
      this.repository.copies(user.id, owned, workIds),
      this.repository.marks(user.id, workIds),
      this.repository.finished(user.id, workIds),
    ]);
    const shelf = new Map<number, OnShelf>();
    for (const { workId, bookId, status, title, author } of copies) {
      const state = finished.has(workId) || isOneOf(READ, status) ? 'Read' : isOneOf(READING, status) ? 'Reading' : 'Yours';
      const before = shelf.get(workId);
      // Of several copies the one that the reader read.
      if (!before || RANK[state] > RANK[before.state!]) shelf.set(workId, { bookId, state, ...(title && { title }), ...(author && { author }) });
    }
    for (const { workId, mark } of marks) {
      const before = shelf.get(workId);
      shelf.set(workId, { ...before, ...(mark === 'Read' ? { state: 'Read' } : {}), mark });
    }
    for (const workId of finished) if (!shelf.has(workId)) shelf.set(workId, { state: 'Read' });
    return shelf;
  }

  mark(userId: number, workId: number | readonly number[], mark: BookMark | null): Promise<void> {
    return this.repository.mark(userId, typeof workId === 'number' ? [workId] : workId, mark);
  }

  /** Every book of the libraries that is one of these works, as far as the reader may see it. */
  async copies(user: RequestUser, workIds: readonly number[]): Promise<{ workId: number; bookId: number }[]> {
    return this.repository.copies(user.id, await this.owned(user), workIds);
  }

  async worksOf(user: RequestUser, bookIds: readonly number[]): Promise<Map<number, number>> {
    return this.repository.worksOf(await this.owned(user), bookIds);
  }

  /** Keeps the scores by which a library is sorted. Waits for them only when there are none, or other sites count now. */
  async score(userId: number, counted: readonly Counted[]): Promise<void> {
    const name = JSON.stringify(counted);
    const last = await this.repository.scored(userId);
    if (last?.counted === name && Date.now() - last.at.getTime() < SCORES_KEEP) return;
    const making = this.make(userId, counted, name);
    if (last?.counted !== name) return making;
    making.catch((error: unknown) => this.logger.warn(`[bookduet.scores] [fail] userId=${userId} errorClass=${classOf(error)} - the last ones stay`));
  }

  /** Keeps them for a reader who may sort by them before any is shown. */
  async scoreAhead(userId: number, counted: readonly Counted[]): Promise<void> {
    const name = JSON.stringify(counted);
    const last = await this.repository.scored(userId);
    if (last?.counted !== name || Date.now() - last.at.getTime() > UNSEEN_SCORES_KEEP) await this.make(userId, counted, name);
  }

  private make(userId: number, counted: readonly Counted[], name: string): Promise<void> {
    const which = `${userId}|${name}`;
    const making = this.scoring.get(which) ?? this.repository.score(userId, counted, name).finally(() => this.scoring.delete(which));
    this.scoring.set(which, making);
    return making;
  }

  @SystemCron('10 4 * * *')
  forgetDeleted(): Promise<void> {
    return this.repository.forgetDeleted();
  }
}

const classOf = (error: unknown) => (error instanceof Error ? error.name : 'UnknownError');
const RANK = { Yours: 0, Reading: 1, Read: 2 };
const isOneOf = (these: readonly string[], status: string | null) => status !== null && these.includes(status);
