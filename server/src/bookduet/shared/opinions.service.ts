import { Injectable } from '@nestjs/common';

import type { RequestUser } from '../../common/types/request-user';
import { BookService } from '../../modules/book/book.service';
import { said } from '../advice/messages';
import { grouped } from '../history/files/grouped';
import { HistoryRepository } from '../history/history.repository';
import { ReadingService } from '../reading/reading.service';
import { SaidService } from '../reading/said.service';
import { ShelfService } from '../shelf/shelf.service';
import { idOf, keyOf } from '../works/work';
import { WorksService, type Asked } from '../works/works.service';
import { digestOf, type Opinion, type Opinions } from './shared';
import { SharedRepository } from './shared.repository';

/** What a reader gave each book, and which aren't for them, wherever they said so. */
@Injectable()
export class OpinionsService {
  constructor(
    private readonly repository: SharedRepository,
    private readonly history: HistoryRepository,
    private readonly reading: ReadingService,
    private readonly said: SaidService,
    private readonly shelf: ShelfService,
    private readonly works: WorksService,
    private readonly books: BookService,
  ) {}

  async digest(user: RequestUser): Promise<string> {
    return digestOf((await this.all(user)).map(({ key, stars, isOut }) => [key, stars, isOut]));
  }

  async of(user: RequestUser, asked: readonly Asked[]): Promise<Opinions> {
    const [books, works] = [await this.all(user), await this.works.of(asked)];
    return { books, keys: works.map((work) => work && keyOf(work.id)) };
  }

  /** From now on it is so. Gives what there is of these books then: a rating may be locked. */
  async keep(user: RequestUser, wanted: readonly Opinion[]): Promise<Opinions> {
    const works = await this.works.get(wanted.flatMap(({ key }) => idOf(key) ?? []));
    const before = new Map((await this.all(user)).map((each) => [each.key, each]));
    const news = new Map(
      wanted.flatMap((each) => {
        const id = works.get(idOf(each.key) ?? 0)?.id;
        return id ? [[id, { ...each, before: before.get(keyOf(id)) }] as const] : [];
      }),
    );
    for (const [id, { isOut, before: old }] of news) {
      if (isOut && !old?.isOut) await this.shelf.mark(user.id, id, 'Never');
      if (!isOut && old?.isOut) await this.repository.bringBack(user.id, id);
    }
    const rated = [...news].filter(([, { stars, before: old }]) => (stars ?? undefined) !== (old?.stars ?? undefined));
    await this.rate(user, new Map(rated.map(([id, { stars }]) => [id, stars ?? null])));
    const now = new Map((await this.all(user)).map((each) => [each.key, each]));
    return { books: [...news.keys()].map((id) => now.get(keyOf(id)) ?? { key: keyOf(id), isOut: false }) };
  }

  /** A book of the library keeps its stars there, and any other in a history. Without stars nothing is to tell of any. */
  private async rate(user: RequestUser, all: ReadonlyMap<number, number | null>): Promise<void> {
    const shelf = await this.shelf.of(user, [...all.keys()]);
    const inLibrary = [...all].flatMap(([id, stars]) => {
      const bookId = shelf.get(id)?.bookId;
      return bookId === undefined ? [] : [{ bookId, stars }];
    });
    for (const [stars, books] of grouped(inLibrary, (each) => each.stars))
      await this.books.bulkSetRating(
        books.map(({ bookId }) => bookId),
        stars,
        user,
      );
    for (const [id, stars] of all) {
      if (stars !== null && shelf.get(id)?.bookId !== undefined) continue;
      const past = await this.history.ofWork(user.id, id);
      if (past !== undefined) await this.history.correct(user.id, past, { stars });
      else if (stars !== null) await this.said.add(user, { key: keyOf(id), stars });
    }
  }

  private async all(user: RequestUser): Promise<Opinion[]> {
    const [signals, out] = await Promise.all([this.reading.signals(user), this.repository.out(user.id)]);
    const works = await this.works.get(out);
    const all = new Map<string, Opinion>(
      signals.flatMap(({ key, title, author, stars }) => (key && stars ? [[key, { key, title, author, stars, isOut: false }] as const] : [])),
    );
    for (const { id, title, author } of works.values())
      all.set(keyOf(id), { ...(all.get(keyOf(id)) ?? { key: keyOf(id), title, author }), isOut: true });
    return [...all.values()].map((each) => said<Opinion>(each)).sort((a, b) => (a.key < b.key ? -1 : 1));
  }
}
