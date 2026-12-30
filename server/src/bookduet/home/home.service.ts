import { Injectable } from '@nestjs/common';

import { HOME_AT_FIRST, HOME_PARTS, type HomeArrangement, type LastOpen, type MyHome, type NextPart, type ShownBook } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import { grouped } from '../history/files/grouped';
import { InfoService } from '../info/info.service';
import type { Signal } from '../reading/reading';
import { ReadingService } from '../reading/reading.service';
import { ShelfService } from '../shelf/shelf.service';
import { ShownService, worthIn } from '../website/shown.service';
import { authorKey, titleKey } from '../works/names';
import { idOf, keyOf, type Work } from '../works/work';
import { WorksService } from '../works/works.service';
import { HomeRepository, type OwnBook } from './home.repository';
import { nextParts, type PlaceIn } from './next';

const MOST_SHOWN = 20;
const AT_ONCE = 40;
const MOST_SERIES = 10;
/** As the app has them in `OwnRows`. */
const [MOST_AUTHORS, OF_ONE_AUTHOR] = [12, 3];
/** The app tells of a place and of how far the reader is one after the other. */
const SAME_MOMENT = 2 * 60_000;

/** The parts of Home that show the reader's own books. */
@Injectable()
export class HomeService {
  constructor(
    private readonly repository: HomeRepository,
    private readonly reading: ReadingService,
    private readonly shelf: ShelfService,
    private readonly shown: ShownService,
    private readonly works: WorksService,
    private readonly info: InfoService,
  ) {}

  async arrangement(userId: number): Promise<MyHome> {
    const [own, phone] = await Promise.all([this.repository.arrangement(userId), this.repository.onPhone(userId)]);
    const { parts = HOME_AT_FIRST, list } = own ?? {};
    // A newer BookDuet may have had more, and a phone has some that are only for phones.
    const onPhone = HOME_PARTS.filter((part) => phone?.includes(part)).sort((a, b) => phone!.indexOf(a) - phone!.indexOf(b));
    return { parts: parts.filter((part) => HOME_PARTS.includes(part)), ...(list && { list }), ...(onPhone.length > 0 && { onPhone }) };
  }

  arrange(userId: number, { parts, list }: HomeArrangement): Promise<void> {
    return this.repository.arrange(userId, { parts, ...(list && { list: { country: list.country.toUpperCase(), id: list.id } }) });
  }

  async lastOpen(user: RequestUser): Promise<LastOpen[]> {
    const rows = await this.repository.lastOpen(user.id, await this.shelf.owned(user));
    return rows.flatMap(({ bookId, anywhere, onPhone }) => {
      const [last, phone] = [anywhere?.getTime() ?? 0, onPhone?.getTime() ?? 0];
      return last || phone ? [{ bookId, at: Math.max(last, phone), onPhone: phone > 0 && phone >= last - SAME_MOMENT }] : [];
    });
  }

  async added(user: RequestUser): Promise<ShownBook[]> {
    return this.booksOf(user, await this.repository.added(user.id, await this.shelf.owned(user), MOST_SHOWN));
  }

  /** The last one said first. */
  async wanted(user: RequestUser): Promise<ShownBook[]> {
    const [own, marked] = await Promise.all([this.repository.shelved(user.id, await this.shelf.owned(user)), this.repository.marked(user.id)]);
    const all = [...own.map((book) => ({ at: book.wantedAt, ...book })), ...marked].sort((a, b) => (b.at?.getTime() ?? 0) - (a.at?.getTime() ?? 0));
    const books = new Map<string, ShownBook>();
    // A few at a time: there may be thousands.
    for (let from = 0; from < all.length && books.size < MOST_SHOWN; from += AT_ONCE)
      for (const book of await this.booksOf(user, all.slice(from, from + AT_ONCE))) if (book.state !== 'Read') books.set(book.key, book);
    return [...books.values()].slice(0, MOST_SHOWN);
  }

  /** The best ones that wait, of the authors with the most finished books: a few of each. */
  async byAuthorsRead(user: RequestUser): Promise<ShownBook[]> {
    const [read, owned, writers] = await Promise.all([this.finished(user), this.shelf.owned(user), this.repository.writers()]);
    const authors = grouped(
      read.filter(({ author }) => authorKey(author)),
      ({ author }) => authorKey(author),
    );
    const most = [...authors].sort(([, a], [, b]) => b.length - a.length).slice(0, MOST_AUTHORS);
    // Sites know some of them by other names.
    const ids = new Map(most.flatMap(([name, books]) => books.flatMap(({ work }) => (work?.authorId ? [[work.authorId, name] as const] : []))));
    const names = new Set(most.map(([name]) => name));
    const inLibrary = writers.flatMap(({ id, name }) => (names.has(authorKey(name)) ? [id] : []));
    const waiting = most.length === 0 ? [] : await this.repository.unreadBy(user.id, owned, [...ids.keys()], inLibrary);
    const authorOf = new Map(waiting.map((book) => [nameOf(book), ids.get(book.authorId ?? 0) ?? authorKey(book.author ?? '')]));
    const best = (await this.waitingOf(user, waiting, read)).sort((a, b) => worthIn(b) - worthIn(a));
    const each = most.map(([name]) => best.filter(({ key }) => authorOf.get(key) === name));
    return Array.from({ length: OF_ONE_AUTHOR }, (_, place) => each.flatMap((their) => their[place] ?? []))
      .flat()
      .slice(0, MOST_SHOWN);
  }

  /** What comes next in the series that the reader is in, as far as they have it. */
  async next(user: RequestUser): Promise<NextPart[]> {
    const [read, owned, named] = await Promise.all([this.finished(user), this.shelf.owned(user), this.repository.series()]);
    const numbered = await this.numbersOf(read.flatMap(({ bookId }) => bookId ?? []));
    const parts = read.map(({ title, author, at, bookId, work, key }) => ({
      ...{ id: key ?? `b${bookId}`, title, author, authorId: work?.authorId, at: at ?? 0, in: placesOf(numbered.get(bookId ?? 0), work) },
    }));
    const keys = [...new Set(parts.flatMap((part) => part.in.map(({ key }) => key)))];
    if (keys.length === 0) return [];
    const isIn = new Set(keys);
    const series = named.flatMap(({ id, name }) => (isIn.has(titleKey(name)) ? [id] : []));
    const waiting = await this.repository.unreadIn(user.id, owned, keys, series);
    const [works, numbers] = await Promise.all([
      this.works.get(waiting.flatMap(({ workId }) => workId ?? [])),
      this.numbersOf(waiting.map(({ bookId }) => bookId)),
    ]);
    const found = nextParts(
      parts,
      waiting.map((book) => {
        const work = works.get(book.workId ?? 0);
        const called = { title: book.title ?? work?.title ?? '', author: book.author ?? work?.author ?? '', authorId: work?.authorId };
        return { ...{ id: nameOf(book), ...called, in: placesOf(numbers.get(book.bookId), work) }, book };
      }),
    );
    const books = await this.waitingOf(
      user,
      found.map(({ part }) => part.book),
      read,
    );
    const shown = new Map(books.map((book) => [book.key, book]));
    return found
      .flatMap(({ part: { id }, series: name, number, after }) => {
        const book = shown.get(id);
        return book ? [{ book, series: name, number, after }] : [];
      })
      .slice(0, MOST_SERIES);
  }

  /** All that the reader finished, here and elsewhere, with what is known of each. */
  private async finished(user: RequestUser): Promise<(Signal & { work?: Work })[]> {
    const read = (await this.reading.signals(user)).filter(({ finished }) => finished);
    const works = await this.works.get(read.flatMap(({ key }) => idOf(key) ?? []));
    return read.map((signal) => ({ ...signal, work: works.get(idOf(signal.key) ?? 0) }));
  }

  private async numbersOf(bookIds: readonly number[]): Promise<Map<number, PlaceIn[]>> {
    const places = new Map<number, PlaceIn[]>();
    for (const { bookId, name, number } of await this.repository.numbers(bookIds))
      places.set(bookId, [...(places.get(bookId) ?? []), { key: titleKey(name), name, number }]);
    return places;
  }

  /** Those that the reader neither read, wherever that was, nor began, nor refused. */
  private async waitingOf(user: RequestUser, own: readonly OwnBook[], read: readonly Signal[]): Promise<ShownBook[]> {
    const done = new Set(read.map(({ key, bookId }) => key ?? `b${bookId}`));
    const books = await this.booksOf(user, own);
    return books.filter(({ key, state, mark }) => state === 'Yours' && mark !== 'Never' && !done.has(key));
  }

  /** Each once, in the same order. */
  private async booksOf(user: RequestUser, books: readonly (Partial<OwnBook> & Pick<OwnBook, 'workId'>)[]): Promise<ShownBook[]> {
    const ids = [...new Set(books.flatMap(({ workId }) => workId ?? []))];
    const [works, used] = await Promise.all([this.works.inOrder(ids), this.info.usedBy(user.id)]);
    const known = new Map((await this.shown.of(user, works, used)).map((book) => [book.key, book]));
    const all = books.flatMap((book): ShownBook[] => {
      const { workId, bookId, title, author } = book;
      const there = workId && known.get(keyOf(workId));
      if (there) return [there];
      return bookId ? [{ key: `b${bookId}`, title: title ?? '', author: author ?? '', genres: [], bookId, state: 'Yours' }] : [];
    });
    return [...new Map(all.map((book) => [book.key, book])).values()];
  }
}

const nameOf = ({ workId, bookId }: OwnBook) => (workId ? keyOf(workId) : `b${bookId}`);

/** Where a book is in its series: as the library says, else as a site does. */
function placesOf(inLibrary: readonly PlaceIn[] = [], work?: Work): PlaceIn[] {
  const number = work?.number;
  if (!work || !number) return [...inLibrary];
  const names = Object.values(work.series);
  const told = names.map((name) => ({ key: titleKey(name), name, number }));
  // Its names in other languages are known by their keys alone.
  const others = work.seriesKeys.map((key) => ({ key, name: names[0], number }));
  return [...new Map([...others, ...told, ...inLibrary].map((place) => [place.key, place])).values()];
}
