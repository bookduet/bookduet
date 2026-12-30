import { BadRequestException, ConflictException, Injectable, NotFoundException } from '@nestjs/common';

import type { ReadBookChange, SaidBook } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import { found } from '../history/files/found';
import { HistoryRepository } from '../history/history.repository';
import { booksOf, SAID, type Kept, type Past } from '../history/past';
import { sameOf } from '../history/same';
import { Turns } from '../history/turns';
import { ShelfService } from '../shelf/shelf.service';
import { idOf } from '../works/work';
import { WorksService } from '../works/works.service';
import { ReadingRepository } from './reading.repository';
import { StarsRepository } from './stars.repository';

/** What a reader says by hand of the books they read elsewhere. */
@Injectable()
export class SaidService {
  constructor(
    private readonly history: HistoryRepository,
    private readonly works: WorksService,
    private readonly reading: ReadingRepository,
    private readonly shelf: ShelfService,
    private readonly stars: StarsRepository,
    private readonly turns: Turns,
  ) {}

  /** Adds a book. Saying the same one again changes its day and stars. */
  async add(user: RequestUser, { key, title, author, finishedOn, stars }: SaidBook): Promise<void> {
    const work = key ? await this.workOf(key) : null;
    const name = { title: work?.title ?? title?.trim() ?? '', author: work?.author ?? author?.trim() ?? '' };
    const [[same, { past }] = [undefined, { past: undefined }]] = booksOf([
      found({ ...name, finished: true, finishedOn: finishedOn ?? null, stars: stars ?? null }),
    ]);
    if (!same || !past) throw new BadRequestException('A book needs a name');
    if (finishedOn && !past.finishedOn) throw new BadRequestException('Nobody finished a book tomorrow');
    const id = await this.turns.alone(user.id, () => this.keep(user.id, past));
    const [workId] = work ? [work.id] : (await this.works.of([past])).map((each) => each?.id);
    if (!workId) return;
    await this.history.link([{ id: await this.history.called(id, same), workId }]);
    if (stars) await this.stars.keep(user.id, new Map([[workId, stars]]));
  }

  /** Puts right what the histories say of a book. */
  async change(user: RequestUser, past: number, { finishedOn, stars, key, counts }: ReadBookChange): Promise<void> {
    const work = key ? await this.workOf(key) : null;
    const isThere = await this.turns.alone(user.id, () =>
      this.history.correct(user.id, past, {
        ...(finishedOn !== undefined && { finishedOn }),
        ...(stars !== undefined && { stars }),
        ...(counts !== undefined && { counts }),
        ...(work && { workId: work.id, maybeId: null, settled: true }),
      }),
    );
    if (!isThere) throw new NotFoundException('There is no such book');
    const of = stars === undefined ? undefined : await this.history.workOf(past);
    if (of) await this.stars.keep(user.id, new Map([[of, stars]]));
  }

  /** All of them, also those that were only ticked as read. */
  async all(user: RequestUser): Promise<Kept[]> {
    return (await this.known(user)).all;
  }

  /** From now on these are all, unless something else is here than what they were made of. Gives what there is then. */
  async replace(user: RequestUser, books: readonly (Kept & { workId?: number })[], isBase: (there: readonly Kept[]) => boolean): Promise<Kept[]> {
    const { id, now } = await this.turns.alone(user.id, async () => {
      const { id: there, said, ticked, all: before } = await this.known(user);
      if (!isBase(before)) throw new ConflictException('It was changed here meanwhile');
      const all = new Map(books.map((book) => [book.past.same, book]));
      for (const [same, { workId }] of ticked) if (!all.has(same)) await this.shelf.mark(user.id, workId, null);
      const kept = [...all.values()].filter((book) => !(ticked.has(book.past.same) && isOnlyTicked(book)));
      const names = new Set(kept.map(({ past }) => past.same));
      const gone = said.map(({ past }) => past.same).filter((same) => !names.has(same));
      if (kept.length + gone.length === 0) return { now: await this.all(user) };
      const saved = await this.history.save({ id: there, userId: user.id, format: SAID, name: '', buys: false }, kept, gone);
      if (!there) await this.history.use(saved);
      const linked = kept.flatMap(({ past: { same }, workId }) => (workId ? [{ same, workId }] : []));
      await this.history.linkByName(saved, linked);
      await this.rate(user.id, saved, changedStars(said, kept));
      return { id: saved, now: await this.all(user) };
    });
    if (id === undefined) return now;
    const unknown = await this.history.unlinked(id);
    const works = await this.works.of(unknown.map(({ title, author, isbn }) => ({ title, author, isbn })));
    await this.history.link(unknown.map(({ id: past }, at) => ({ id: past, workId: works[at]?.id })));
    return now;
  }

  private async known(user: RequestUser) {
    const [[there], marked] = await Promise.all([this.history.all(user.id, { format: SAID }), this.reading.marked(user.id)]);
    const [kept, works] = await Promise.all([there ? this.history.kept(there.id) : [], this.works.get(marked)]);
    const said = there && kept.length > 0 ? await this.asRatedNow(user.id, there.id, kept) : kept;
    const names = new Set(said.map(({ past }) => past.same));
    const ticked = new Map(
      [...works.values()]
        .map(({ id, title, author }) => ({ ...onlyTicked(title, author), workId: id }))
        .map((each) => [each.past.same, each] as const),
    );
    for (const same of names) ticked.delete(same);
    const all: Kept[] = [...said, ...ticked.values()].sort((a, b) => (a.past.same < b.past.same ? -1 : 1));
    return { id: there?.id, said, ticked, all };
  }

  /** With the stars that count now: the reader may have rated a book elsewhere since they said so. */
  private async asRatedNow(userId: number, historyId: number, said: readonly Kept[]): Promise<Kept[]> {
    const [ids, rated] = await Promise.all([this.history.worksIn(historyId), this.reading.rated(userId)]);
    const now = new Map(rated.map(({ workId, stars }) => [workId, stars]));
    return said.map((book) => {
      const stars = now.get(ids.get(book.past.same) ?? 0);
      return stars === undefined ? book : { ...book, past: { ...book.past, stars } };
    });
  }

  /** Else those that were given before would still count. */
  private async rate(userId: number, historyId: number, changed: ReadonlyMap<string, number | null>): Promise<void> {
    if (changed.size === 0) return;
    const works = await this.history.worksIn(historyId);
    const given = [...changed].flatMap(([same, stars]) => (works.has(same) ? [[works.get(same)!, stars] as const] : []));
    await this.stars.keep(userId, new Map(given));
  }

  /** Adds it to the one history of what this reader says, and begins that when it is the first. */
  private async keep(userId: number, past: Past): Promise<number> {
    const [there] = await this.history.all(userId, { format: SAID });
    // The reader said so, whoever else reads it.
    const id = await this.history.save({ id: there?.id, userId, format: SAID, name: '', buys: false }, [{ past, counts: true, sittings: [] }]);
    if (!there) await this.history.use(id);
    return id;
  }

  private async workOf(key: string) {
    const work = (await this.works.get([idOf(key) ?? 0])).values().next().value;
    if (!work) throw new NotFoundException('There is no such book');
    return work;
  }
}

/** The app has whole stars. */
const isSame = (old: number | null | undefined, now: number | null) =>
  old === now || (typeof old === 'number' && now !== null && Number.isInteger(now) && Math.round(old) === now);

/** By the names of the books that were there before. */
function changedStars(before: readonly Kept[], now: readonly Kept[]): Map<string, number | null> {
  const old = new Map(before.map(({ past }) => [past.same, past.stars]));
  return new Map(now.flatMap(({ past: { same, stars } }) => (old.has(same) && !isSame(old.get(same), stars) ? [[same, stars] as const] : [])));
}

const NOTHING = { isbn: null, series: null, genres: [], startedOn: null, finishedOn: null, stars: null, minutes: null, forChildren: false };
const onlyTicked = (title: string, author: string): Kept => ({
  past: { ...NOTHING, same: sameOf(title, author), title, author, finished: true, opened: true },
  ...{ counts: true, sittings: [] },
});
const isOnlyTicked = ({ past, counts }: Kept) => past.finished && counts && past.finishedOn === null && past.stars === null;
