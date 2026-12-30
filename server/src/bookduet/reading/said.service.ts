import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';

import type { ReadBookChange, SaidBook } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import { found } from '../history/files/found';
import { HistoryRepository } from '../history/history.repository';
import { booksOf, SAID, type Past } from '../history/past';
import { Turns } from '../history/turns';
import { idOf } from '../works/work';
import { WorksService } from '../works/works.service';

/** What a reader says by hand of the books they read elsewhere. */
@Injectable()
export class SaidService {
  private readonly turns = new Turns();

  constructor(
    private readonly history: HistoryRepository,
    private readonly works: WorksService,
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
    if (workId) await this.history.link([{ id: await this.history.called(id, same), workId }]);
  }

  /** Puts right what the histories say of a book. */
  async change(user: RequestUser, past: number, { finishedOn, stars, key, counts }: ReadBookChange): Promise<void> {
    const work = key ? await this.workOf(key) : null;
    const isThere = await this.history.correct(user.id, past, {
      ...(finishedOn !== undefined && { finishedOn }),
      ...(stars !== undefined && { stars }),
      ...(counts !== undefined && { counts }),
      ...(work && { workId: work.id, maybeId: null, settled: true }),
    });
    if (!isThere) throw new NotFoundException('There is no such book');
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
