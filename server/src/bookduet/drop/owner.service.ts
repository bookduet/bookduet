import { BadRequestException, ConflictException, ForbiddenException, Inject, Injectable, NotFoundException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { setTimeout as pause } from 'node:timers/promises';
import type { Drops } from '@bookorbit/types';

import type { RequestUser } from '../../common/types/request-user';
import { BookMergeService } from '../../modules/book-merge/book-merge.service';
import { dropConfig } from './drop.config';
import { DropRepository } from './drop.repository';
import { DropService } from './drop.service';

const MOST = 50;
/** On the same disk it takes a moment. A longer one goes on by itself, and the question goes away with it. */
const LOOKS = 100;
const BETWEEN = 200;

/** What the owner of the server sees and says of the drop folder. */
@Injectable()
export class OwnerService {
  constructor(
    @Inject(dropConfig.KEY) private readonly config: ConfigType<typeof dropConfig>,
    private readonly drops: DropService,
    private readonly repository: DropRepository,
    private readonly merges: BookMergeService,
  ) {}

  async get(user: RequestUser): Promise<Drops> {
    mustOwn(user);
    const [target, all, chosen, questions, recent] = await Promise.all([
      this.drops.target(),
      this.repository.libraries(),
      this.repository.chosen(),
      this.repository.questions(MOST),
      this.repository.recent(MOST),
    ]);
    const libraries = all.filter((library) => !library.readOnly).map(({ id, name }) => ({ id, name }));
    const library = libraries.find(({ id }) => id === chosen) ?? (chosen === null && libraries.length === 1 ? libraries[0] : null);
    return { path: this.config.path, problem: typeof target === 'string' ? target : null, library, libraries, questions, recent };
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
    for (let look = 0; look < LOOKS; look++) {
      const { status } = await this.merges.getJob(jobId, user);
      if (status === 'done') return;
      if (status === 'failed' || status === 'rolled_back') throw new ConflictException('The two books could not be put together');
      await pause(BETWEEN);
    }
    throw new ConflictException({ message: 'The two books are still being put together', errorCode: 'MERGE_IN_PROGRESS' });
  }
}

function mustOwn(user: RequestUser): void {
  if (!user.isSuperuser) throw new ForbiddenException('Only the owner of the server can sort dropped books');
}
