import { Injectable } from '@nestjs/common';

import type { RequestUser } from '../../common/types/request-user';
import { BookService } from '../../modules/book/book.service';
import { said } from '../advice/messages';
import { grouped } from '../history/files/grouped';
import { ReadingService } from '../reading/reading.service';
import { StarsRepository } from '../reading/stars.repository';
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
    private readonly reading: ReadingService,
    private readonly stars: StarsRepository,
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
    const turned = (isOut: boolean) => [...news].filter(([, each]) => each.isOut === isOut && !!each.before?.isOut !== isOut).map(([id]) => id);
    await this.shelf.mark(user.id, turned(true), 'Never');
    await this.repository.bringBack(user.id, turned(false));
    const rated = [...news].filter(([, { stars, before: old }]) => (stars ?? undefined) !== (old?.stars ?? undefined));
    await this.rate(user, new Map(rated.map(([id, { stars }]) => [id, stars ?? null])));
    const now = new Map((await this.all(user, { afterChange: true })).map((each) => [each.key, each]));
    return { books: [...news.keys()].map((id) => now.get(keyOf(id)) ?? { key: keyOf(id), isOut: false }) };
  }

  /** A book of the library keeps its stars there, and none are none for all of its copies. */
  private async rate(user: RequestUser, all: ReadonlyMap<number, number | null>): Promise<void> {
    const ids = [...all.keys()];
    const [shelf, copies] = [await this.shelf.of(user, ids), await this.shelf.copies(user, ids)];
    const inLibrary = copies
      .map(({ workId, bookId }) => ({ workId, bookId, stars: all.get(workId) ?? null }))
      .filter(({ workId, bookId, stars }) => stars === null || shelf.get(workId)?.bookId === bookId);
    for (const [stars, books] of grouped(inLibrary, (each) => each.stars))
      await this.books.bulkSetRating(
        books.map(({ bookId }) => bookId),
        stars,
        user,
      );
    const isKeptThere = new Set(inLibrary.filter(({ stars }) => stars !== null).map(({ workId }) => workId));
    await this.stars.keep(user.id, new Map([...all].map(([id, stars]) => [id, isKeptThere.has(id) ? undefined : stars])));
  }

  private async all(user: RequestUser, when = { afterChange: false }): Promise<Opinion[]> {
    const [signals, out] = await Promise.all([this.reading.signals(user, when), this.repository.out(user.id)]);
    const works = await this.works.get(out);
    const all = new Map<string, Opinion>(
      signals.flatMap(({ key, title, author, stars }) => (key && stars ? [[key, { key, title, author, stars, isOut: false }] as const] : [])),
    );
    for (const { id, title, author } of works.values())
      all.set(keyOf(id), { ...(all.get(keyOf(id)) ?? { key: keyOf(id), title, author }), isOut: true });
    return [...all.values()].map((each) => said<Opinion>(each)).sort((a, b) => (a.key < b.key ? -1 : 1));
  }
}
