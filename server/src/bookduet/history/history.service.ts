import { ConflictException, Injectable, NotFoundException, UnprocessableEntityException } from '@nestjs/common';

import type {
  BroughtHistory,
  CameHistory,
  HistoryBooks,
  HistoryColumns,
  HistoryDetails,
  HistoryFault,
  HistoryOutcome,
  HistoryProfile,
  UnsureBook,
} from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { AdviceService } from '../advice/advice.service';
import type { Used } from '../info/choices.service';
import { SiteProblem, type Ask } from '../info/info-source';
import { InfoService } from '../info/info.service';
import { ShelfService } from '../shelf/shelf.service';
import { ShownService } from '../website/shown.service';
import { forChildren } from '../works/genres';
import { idOf } from '../works/work';
import { WorksService } from '../works/works.service';
import type { HistoryAccount } from './accounts/account';
import { ACCOUNTS } from './accounts/accounts';
import { readApart } from './apart';
import { HistoryProblem, type FoundPast } from './files/found';
import { HistoryRepository, type KeptAs, type PastRow, type Wish } from './history.repository';
import { booksOf, isEqual, isSameHistory, renewed, type Kept } from './past';
import { Turns } from './turns';

const PAGE = 100;
/** How many books are recognised at once. */
const AT_ONCE = 500;
/** How many books the reader is asked about at once. */
const ASKED = 50;

/** Brings what a reader read elsewhere, says what is in it, and takes it out again. */
@Injectable()
export class HistoryService {
  constructor(
    private readonly repository: HistoryRepository,
    private readonly works: WorksService,
    private readonly info: InfoService,
    private readonly advice: AdviceService,
    private readonly shelf: ShelfService,
    private readonly shown: ShownService,
    private readonly turns: Turns,
  ) {}

  all(user: RequestUser): Promise<BroughtHistory[]> {
    return this.repository.all(user.id);
  }

  /** Brings the histories in the file at `at`, which the reader called `name`. A table that no format has is only looked at. */
  async bringFile(user: RequestUser, at: string, name: string, folder: string, columns?: HistoryColumns): Promise<CameHistory> {
    const inFile = await answered(() => readApart({ at, name, folder, columns }));
    if ('table' in inFile) return inFile;
    const histories: number[] = [];
    for (const { format, buys, books } of inFile.histories) histories.push(await this.bring(user, { format, buys, name }, books));
    return { histories };
  }

  async findProfile(user: RequestUser, site: string, name: string): Promise<HistoryProfile> {
    const { account, ask } = await this.accountOf(user, site);
    const profile = await answered(async () => account.find?.(name, ask));
    if (!profile) throw new NotFoundException('Nobody has this name there');
    return profile;
  }

  async bringAccount(user: RequestUser, site: string, { id, name }: { id?: string; name: string }): Promise<CameHistory> {
    const { account, ask } = await this.accountOf(user, site);
    if (account.isPublic === !id) throw new NotFoundException('No such profile');
    const books = await answered(() => account.read(ask, id ?? ''));
    return { histories: [await this.bring(user, { format: account.id, buys: false, name }, books)] };
  }

  async details(user: RequestUser, id: number): Promise<HistoryDetails> {
    return { ...(await this.theirs(user, id)), groups: await this.repository.groups(id) };
  }

  async books(user: RequestUser, id: number, wish: Wish): Promise<HistoryBooks> {
    await this.theirs(user, id);
    const { rows, count } = await this.repository.page(id, wish, PAGE);
    const ids = rows.flatMap(({ workId }) => workId ?? []);
    const [works, shelf] = await Promise.all([this.works.get(ids), this.shelf.of(user, ids)]);
    const books = rows.map(({ workId, group, minutes, ...row }) => ({
      ...{ id: row.id, title: row.title, author: row.author, group, counts: row.counts, isFinished: row.finished },
      ...{ finishedOn: row.finishedOn ?? undefined, stars: row.stars ?? undefined, minutes: minutes ?? undefined },
      ...{ cover: works.get(workId ?? 0)?.cover ?? undefined, bookId: shelf.get(workId ?? 0)?.bookId },
    }));
    return { books, count };
  }

  count(user: RequestUser, id: number, { counts, ...which }: Parameters<HistoryRepository['change']>[1] & { counts: boolean }): Promise<void> {
    return this.turns.alone(user.id, async () => {
      await this.theirs(user, id);
      await this.repository.change(id, which, { counts });
    });
  }

  /** From now on what is ticked counts. Sites are asked about it in the background. */
  async use(user: RequestUser, id: number): Promise<void> {
    await this.theirs(user, id);
    await this.begin(user, id);
  }

  digests(user: RequestUser) {
    return this.repository.digests(user.id);
  }

  /** All that is in a history that counts. */
  async whole(user: RequestUser, id: number): Promise<{ history: BroughtHistory & { buys: boolean }; books: KeptAs[]; digest: string }> {
    const [history, digest] = [await this.theirs(user, id), await this.digestOf(user, id)];
    return { history, books: await this.repository.kept(id), digest };
  }

  /**
   * Keeps a history as the app has it, where the reader said what counts. With an id it takes the place of what is here,
   * as long as that is still what it is `based` on. One that is here already, word for word, isn't begun again: the app
   * asks once more when it got no answer.
   */
  take(
    user: RequestUser,
    { id, based, format, name, buys }: { id?: number; based?: string; format: string; name: string; buys: boolean },
    books: readonly (Kept & { workId?: number })[],
  ): Promise<{ id: number; digest: string }> {
    return this.turns.alone(user.id, async () => {
      const from = id === undefined ? { format, name, buys, fromPhone: true } : keptAs(await this.theirs(user, id));
      if (id !== undefined && (await this.digestOf(user, id)) !== based) throw new ConflictException('It was changed here meanwhile');
      const all = new Map(books.map((book) => [book.past.same, book]));
      const same = id === undefined ? await this.find(user, format, [...all.values()]) : undefined;
      if (same) return same;
      const old = id === undefined ? [] : (await this.repository.kept(id)).map(({ past }) => past.same);
      const now = await this.repository.save(
        { id, userId: user.id, ...from },
        [...all.values()],
        old.filter((same) => !all.has(same)),
      );
      await this.repository.linkByName(
        now,
        [...all].flatMap(([same, { workId }]) => (workId ? [{ same, workId }] : [])),
      );
      await this.recognise(now, false);
      if (id === undefined) await this.begin(user, now);
      return { id: now, digest: await this.digestOf(user, now) };
    });
  }

  async outcome(user: RequestUser, id: number): Promise<HistoryOutcome> {
    return { ...(await this.theirs(user, id)), ...(await this.repository.outcome(id)) };
  }

  async unsure(user: RequestUser, id: number): Promise<UnsureBook[]> {
    await this.theirs(user, id);
    const rows = await this.repository.unsure(id, ASKED);
    const works = await this.works.get(rows.map(({ maybeId }) => maybeId!));
    const known = [...new Map([...works.values()].map((work) => [work.id, work])).values()];
    const shown = await this.shown.of(user, known, await this.info.usedBy(user.id));
    const cards = new Map(known.map((work, at) => [work.id, shown[at]]));
    return rows.flatMap(({ id: book, title, author, finishedOn, maybeId }) => {
      const maybe = cards.get(works.get(maybeId!)?.id ?? 0);
      return maybe ? [{ id: book, title, author, finishedOn: finishedOn ?? undefined, maybe }] : [];
    });
  }

  /** The reader said which book it is, or that it can stay as the file has it. */
  async settle(user: RequestUser, id: number, book: number, key: string | null): Promise<void> {
    await this.theirs(user, id);
    const work = key === null ? null : (await this.works.get([idOf(key) ?? 0])).values().next().value;
    if (work === undefined) throw new NotFoundException('There is no such book');
    const now = { settled: true, maybeId: null, ...(work && { workId: work.id }) };
    const changed = await this.turns.alone(user.id, () => this.repository.change(id, { books: [book] }, now));
    if (changed === 0) throw new NotFoundException('There is no such book in it');
  }

  remove(user: RequestUser, id: number): Promise<void> {
    return this.turns.alone(user.id, async () => {
      await this.theirs(user, id);
      await this.repository.remove(id);
    });
  }

  @SystemCron('40 4 * * *')
  forgetDeleted(): Promise<void> {
    return this.repository.forgetDeleted();
  }

  /** Adds these books, or brings the same history up to date when it was brought before. */
  private bring(user: RequestUser, from: { format: string; name: string; buys: boolean }, found: readonly FoundPast[]): Promise<number> {
    return this.turns.alone(user.id, async () => {
      const books = booksOf(found);
      if (books.size === 0) throw refused('empty');
      for (const { id } of await this.repository.all(user.id, { format: from.format })) {
        const old = await this.repository.kept(id);
        const isSame = isSameHistory(
          old.map(({ past }) => past.same),
          books,
        );
        if (!isSame) continue;
        const { kept, gone } = renewed(old, books);
        await this.repository.save({ id, userId: user.id, ...from }, kept, gone);
        return this.recognise(id);
      }
      return this.recognise(await this.repository.save({ userId: user.id, ...from }, renewed([], books).kept));
    });
  }

  private async find(user: RequestUser, format: string, books: readonly Kept[]) {
    for (const there of await this.repository.digests(user.id)) {
      if (there.format === format && isEqual(await this.repository.kept(there.id), books)) return { id: there.id, digest: there.digest };
    }
    return undefined;
  }

  private async digestOf(user: RequestUser, id: number): Promise<string> {
    const [history] = await this.repository.digests(user.id, id);
    if (!history) throw new NotFoundException('There is no such history');
    return history.digest;
  }

  private async begin(user: RequestUser, id: number): Promise<void> {
    await this.repository.use(id);
    const works = await this.works.get(await this.repository.counting(id));
    void this.advice.later([...works.values()], await this.info.usedBy(user.id));
  }

  /** Finds out which works the books are, without asking anyone, and `leavesOut` those that look like children's. */
  private async recognise(id: number, leavesOut = true): Promise<number> {
    for (const books of chunks(await this.repository.unlinked(id))) {
      const works = await this.works.of(books.map(askedOf));
      await this.repository.link(books.map((book, at) => ({ id: book.id, workId: works[at]?.id })));
      // A guess, as the reader sees what is left out.
      const childrens = books.filter((book, at) => leavesOut && !book.forChildren && works[at] && forChildren(works[at])).map((book) => book.id);
      if (childrens.length > 0) await this.repository.change(id, { books: childrens }, { forChildren: true, counts: false });
    }
    for (const books of chunks(await this.repository.unknown(id))) {
      const likely = await this.works.match(books.map(askedOf));
      await this.repository.link(
        books.map((book, at) => ({ id: book.id, maybeId: likely[at].find(({ work }) => work.id !== book.workId)?.work.id })),
      );
    }
    return id;
  }

  private async theirs(user: RequestUser, id: number): Promise<BroughtHistory & { buys: boolean }> {
    const [history] = await this.repository.all(user.id, { id });
    if (!history) throw new NotFoundException('There is no such history');
    return history;
  }

  private async accountOf(user: RequestUser, site: string): Promise<{ account: HistoryAccount; ask: Ask }> {
    const account = ACCOUNTS.find(({ id }) => id === site);
    const used: Used[] = account ? await this.info.usedBy(user.id) : [];
    const ask = this.info.siteFor(site, used);
    if (!account || !ask) throw new NotFoundException('No such site');
    if (!account.isPublic && !ask.token) throw refused('wrong-key');
    return { account, ask };
  }
}

const keptAs = ({ format, name, buys }: BroughtHistory & { buys: boolean }) => ({ format, name, buys });
const askedOf = ({ title, author, isbn }: PastRow) => ({ title, author, isbn });

function chunks<T>(all: readonly T[]): T[][] {
  return Array.from({ length: Math.ceil(all.length / AT_ONCE) }, (_, at) => all.slice(at * AT_ONCE, (at + 1) * AT_ONCE));
}

const refused = (fault: HistoryFault) => new UnprocessableEntityException({ errorCode: fault, message: 'This history can not be read' });

/** What went wrong, as the reader can do something about it. */
async function answered<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    if (error instanceof HistoryProblem) throw refused(error.why);
    if (error instanceof SiteProblem) throw refused(error.kind === 'refused' ? 'wrong-key' : 'unreachable');
    throw error;
  }
}
