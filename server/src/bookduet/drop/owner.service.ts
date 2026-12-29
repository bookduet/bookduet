import { BadRequestException, ConflictException, ForbiddenException, Inject, Injectable, NotFoundException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { setTimeout as pause } from 'node:timers/promises';
import type { DropReport, Drops } from '@bookorbit/types';

import type { RequestUser } from '../../common/types/request-user';
import { BookMergeService } from '../../modules/book-merge/book-merge.service';
import { dropConfig } from './drop.config';
import { DropRepository } from './drop.repository';
import { DropService, theOne } from './drop.service';
import { pathOf } from './marks';
import { isThere } from './moving';

const MOST = 50;
const MOST_PROBLEMS = 200;
const AT_ONCE = 1_000;
/** On the same disk it takes a moment. A longer one goes on by itself, and the question goes away with it. */
const LONGEST = 20_000;
const BETWEEN = 200;

/** What the owner of the server sees and says of the drop folder. */
@Injectable()
export class OwnerService {
  /** Questions that are being answered: two answers at once would both be believed. */
  private readonly answering = new Set<number>();

  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    private readonly drops: DropService,
    private readonly repository: DropRepository,
    private readonly merges: BookMergeService,
  ) {}

  async get(user: RequestUser): Promise<Drops> {
    mustOwn(user);
    const [target, all, chosen, { questions, waiting }, recent, problems] = await Promise.all([
      this.drops.target(),
      this.repository.libraries(),
      this.repository.chosen(),
      this.repository.questions(MOST),
      this.repository.reports(['joined', 'own', 'asked'], MOST),
      this.problems(),
    ]);
    const libraries = all.filter((library) => !library.readOnly).map(({ id, name }) => ({ id, name }));
    const one = theOne(all, chosen);
    const library = one && { id: one.id, name: one.name };
    return {
      path: this.config.path,
      problem: typeof target === 'string' ? target : null,
      library,
      libraries,
      questions,
      waiting,
      problems,
      recent: recent.map(shown),
    };
  }

  /**
   * Whoever took a file out of the folder knows about it. But its report stays, as the disk with it may only be away:
   * without it, a second copy would be filed as a book.
   */
  private async problems(): Promise<DropReport[]> {
    const there: DropReport[] = [];
    for (let from = 0; there.length < MOST_PROBLEMS; from += AT_ONCE) {
      const some = await this.repository.problems(AT_ONCE, from);
      const are = await Promise.all(some.map((each) => isThere(pathOf(each.mark), null).catch(() => true)));
      there.push(...some.filter((_, at) => are[at]).map(shown));
      if (some.length < AT_ONCE) break;
    }
    return there.slice(0, MOST_PROBLEMS);
  }

  async choose(user: RequestUser, libraryId: number): Promise<void> {
    mustOwn(user);
    const isOne = (await this.repository.libraries()).some(({ id, readOnly }) => id === libraryId && !readOnly);
    if (!isOne) throw new BadRequestException('Books can only go to a library that keeps a folder for each book and can be written to');
    await this.repository.choose(libraryId);
  }

  /** If it is the same, the recording moves into the folder of the book. */
  async answer(user: RequestUser, id: number, same: boolean): Promise<void> {
    mustOwn(user);
    if (this.answering.has(id)) throw inProgress();
    this.answering.add(id);
    const answered = this.act(user, id, same).finally(() => this.answering.delete(id));
    const late = pause(LONGEST, undefined, { ref: false }).then(() => {
      throw inProgress();
    });
    await Promise.race([answered, late]);
  }

  private async act(user: RequestUser, id: number, same: boolean): Promise<void> {
    const question = await this.repository.question(id);
    if (!question?.bookId || !question.otherId) throw new NotFoundException('This question was answered already');
    if (same) await this.merge(user, question.bookId, question.otherId);
    await this.repository.answer(id, same);
  }

  private async merge(user: RequestUser, sourceId: number, targetBookId: number): Promise<void> {
    const books = { targetBookId, sourceBookIds: [sourceId] };
    const { previewToken, blockers } = await this.merges.preview(books, user);
    if (!previewToken) throw new ConflictException({ message: 'The two books cannot be put together now', errorCode: blockers[0]?.code });
    const { jobId } = await this.merges.start({ ...books, previewToken }, user);
    for (;;) {
      const { status } = await this.merges.getJob(jobId, user);
      if (status === 'done') return;
      if (status === 'failed' || status === 'rolled_back') throw new ConflictException('The two books could not be put together');
      await pause(BETWEEN);
    }
  }
}

const inProgress = () => new ConflictException({ message: 'The two books are still being put together', errorCode: 'MERGE_IN_PROGRESS' });

type Marked = DropReport & { mark: string };
const shown = ({ id, at, title, author, how, bookId, why }: Marked): DropReport => ({ id, at, title, author, how, bookId, why });

function mustOwn(user: RequestUser): void {
  if (!user.isSuperuser) throw new ForbiddenException('Only the owner of the server can sort dropped books');
}
