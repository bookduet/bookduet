import { Injectable } from '@nestjs/common';

import type { Liking } from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { HistoryService } from '../history/history.service';
import { SAID, type Kept } from '../history/past';
import { SaidService } from '../reading/said.service';
import { MineRepository } from '../taste/mine.repository';
import { nameInApp } from '../works/genres';
import { idOf, keyOf } from '../works/work';
import { WorksService } from '../works/works.service';
import { OpinionsService } from './opinions.service';
import { digestOf, keptOf, sharedBookOf, type SharedAs, type SharedBook, type SharedHistory, type SharedNow } from './shared';
import { SharedRepository } from './shared.repository';

const toApp = (likings: readonly Liking[]): Liking[] => likings.map(({ kind, name }) => ({ kind, name: kind === 'Genre' ? nameInApp(name) : name }));

/** Tells the app what the website knows of the reader, and the other way round. Which of the two is newer the app finds out. */
@Injectable()
export class SharedService {
  constructor(
    private readonly repository: SharedRepository,
    private readonly history: HistoryService,
    private readonly said: SaidService,
    private readonly opinions: OpinionsService,
    private readonly taste: MineRepository,
    private readonly works: WorksService,
  ) {}

  async now(user: RequestUser): Promise<SharedNow> {
    const [taste, histories, said, opinions] = await Promise.all([
      ...([this.taste.said(user.id), this.history.digests(user), this.saidNow(user), this.opinions.digest(user)] as const),
    ]);
    // After the histories: one that goes meanwhile would be in neither, and the app would bring it again.
    const { id, removed } = await this.repository.of(user.id);
    return { id, removed, taste: { ...taste, likes: toApp(taste.likes), never: toApp(taste.never) }, histories, said: digestOf(said), opinions };
  }

  async one(user: RequestUser, id: number): Promise<SharedHistory> {
    const { history, books, digest } = await this.history.whole(user, id);
    const works = await this.works.get(books.flatMap(({ settledAs }) => settledAs ?? []));
    const keyFor = (workId: number | null) => (workId && works.has(workId) ? keyOf(works.get(workId)!.id) : undefined);
    const { format, name, buys } = history;
    return { format, name, buys, digest, books: books.map(({ settledAs, ...book }) => sharedBookOf(book, keyFor(settledAs))) };
  }

  /** Without an `id` it is a new one. */
  async keep(user: RequestUser, { books, ...history }: SharedHistory, id?: number): Promise<SharedAs> {
    return this.history.take(user, { ...history, id }, await this.keptOf(books));
  }

  remove(user: RequestUser, id: number): Promise<void> {
    return this.history.remove(user, id);
  }

  async allSaid(user: RequestUser): Promise<SharedHistory> {
    const books = await this.saidNow(user);
    return { format: SAID, name: '', buys: false, books, digest: digestOf(books) };
  }

  async keepSaid(user: RequestUser, { books, based }: SharedHistory): Promise<SharedAs> {
    const digest = (there: readonly Kept[]) => digestOf(there.map((book) => sharedBookOf(book)));
    return { digest: digest(await this.said.replace(user, await this.keptOf(books), (there) => digest(there) === based)) };
  }

  keepHome(user: RequestUser, parts: string[]): Promise<void> {
    return this.repository.keepHome(user.id, parts);
  }

  @SystemCron('50 4 * * *')
  forgetDeleted(): Promise<void> {
    return this.repository.forgetDeleted();
  }

  /** With the works that the app knows them as. */
  private async keptOf(books: readonly SharedBook[]) {
    const works = await this.works.get(books.flatMap(({ key }) => idOf(key) ?? []));
    const now = Date.now();
    return books.map((book) => ({ ...keptOf(book, now), workId: works.get(idOf(book.key) ?? 0)?.id }));
  }

  private async saidNow(user: RequestUser): Promise<SharedBook[]> {
    return (await this.said.all(user)).map((book) => sharedBookOf(book));
  }
}
