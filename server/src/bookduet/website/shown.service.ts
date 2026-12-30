import { Injectable } from '@nestjs/common';

import type { ShownBook } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import { AdviceService } from '../advice/advice.service';
import type { KnownBook } from '../advice/messages';
import type { Used } from '../info/choices.service';
import { worthOf } from '../score/score';
import { ShelfService } from '../shelf/shelf.service';
import { idOf, type Work } from '../works/work';
import { WorksService } from '../works/works.service';

/** Makes the books of our pages: what is known of each, and what the reader has of it. */
@Injectable()
export class ShownService {
  constructor(
    private readonly advice: AdviceService,
    private readonly works: WorksService,
    private readonly shelf: ShelfService,
  ) {}

  async of(user: RequestUser, works: readonly Work[], used: readonly Used[], languages: readonly string[] = []): Promise<ShownBook[]> {
    const shown = await this.books(user, await this.advice.known(works, used, languages), works);
    return [...shown.values()];
  }

  /** By their keys, in the same order. */
  async books(user: RequestUser, books: readonly KnownBook[], known?: readonly Work[]): Promise<Map<string, ShownBook>> {
    const ids = books.flatMap((book) => idOf(book.key) ?? []);
    const [works, shelf] = await Promise.all([known ? new Map(known.map((work) => [work.id, work])) : this.works.get(ids), this.shelf.of(user, ids)]);
    return new Map(
      books.map((book) => {
        const id = idOf(book.key)!;
        return [book.key, { ...plain(book), genres: works.get(id)?.genres ?? [], ...shelf.get(id) }];
      }),
    );
  }
}

/** By how well and by how many it is rated. */
export const worthIn = ({ score, ratings }: ShownBook) => (score && ratings ? worthOf({ score, ratings }) : 0);

/** Without what the app finds the reader's own by, and what only its rows tell. */
function plain({ key, title, author, series, number, language, year, cover, score, ratings, audio, minutes }: KnownBook) {
  return { key, title, author, series, number, language, year, cover, score, ratings, audio, minutes };
}
