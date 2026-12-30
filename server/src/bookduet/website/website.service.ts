import { Injectable, Logger, NotFoundException } from '@nestjs/common';

import type {
  BestAuthors,
  BestRated,
  Bestsellers,
  BookMark,
  BookOffer,
  BookOffers,
  BookPage,
  BookRatings,
  GenreChoice,
  LibraryScore,
  RatingSources,
  ShownBook,
  WebsiteChoice,
} from '@bookorbit/types';
import { SystemCron } from '../../common/decorators/system-cron.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { AdviceService, countedOf, marksOf, type BestAsked } from '../advice/advice.service';
import type { KnownBook, ScoreDetails } from '../advice/messages';
import type { Change, Used } from '../info/choices.service';
import { InfoService } from '../info/info.service';
import { LibraryService } from '../library/library.service';
import { scoreOf, worthOf } from '../score/score';
import { ShelfService } from '../shelf/shelf.service';
import { genreName, genreOf, GENRE_IDS } from '../works/genres';
import { idOf, keyOf, type Work } from '../works/work';
import { WorksService } from '../works/works.service';
import { WebsiteRepository } from './website.repository';

export interface BestWanted extends BestAsked {
  above?: number;
  mine: boolean;
  free: boolean;
}

/** Answers our pages of the website: what the app is told too, and which of it is the reader's. */
@Injectable()
export class WebsiteService {
  private readonly logger = new Logger(WebsiteService.name);
  private isScoring = false;

  constructor(
    private readonly advice: AdviceService,
    private readonly info: InfoService,
    private readonly works: WorksService,
    private readonly shelf: ShelfService,
    private readonly library: LibraryService,
    private readonly repository: WebsiteRepository,
  ) {}

  async bestsellers(user: RequestUser, country: string): Promise<Bestsellers> {
    // Who looks at the shops of another country still has the scores of their own.
    const [there, used] = await Promise.all([this.info.usedBy(user.id, country, false), this.info.usedBy(user.id)]);
    const { charts, isAll } = await this.advice.charts(there, used);
    const shown = await this.shown(
      user,
      charts.flatMap(({ list }) => list.books),
    );
    return {
      country: country.toUpperCase(),
      isAll,
      lists: charts.map(({ audio, list: { id, name, updatedAt, books } }) => {
        const placed = books.map((book, at) => ({ ...shown.get(book.key)!, place: at + 1 }));
        return {
          ...{ id, name, updatedAt: updatedAt ?? 0, audio },
          books: placed.sort((a, b) => worthIn(b) - worthIn(a) || a.place - b.place),
        };
      }),
    };
  }

  async best(user: RequestUser, wanted: BestWanted): Promise<BestRated> {
    const used = await this.info.usedBy(user.id);
    const genre = wanted.genre ? genreOf(wanted.genre) : null;
    if (wanted.genre && !genre) return { books: [], count: 0 };
    const { order, languages, atLeast, audio, skip, above, mine, free } = wanted;
    const givenBy = free ? used.filter(({ source }) => source.isFree).map(({ source }) => source.id) : undefined;
    const owned = mine ? await this.shelf.owned(user) : undefined;
    const wish = { order, genre, languages, atLeast, audio, skip, above, owned, givenBy };
    const { ids, count } = await this.advice.bestOf(countedOf(used), wish);
    return { books: await this.shownOf(user, await this.works.inOrder(ids), used, languages), count };
  }

  async authors(user: RequestUser, asked: string | undefined, languages: readonly string[], mine: boolean): Promise<BestAuthors> {
    const genre = asked ? genreOf(asked) : null;
    if (asked && !genre) return { authors: [] };
    const owned = mine ? await this.shelf.owned(user) : undefined;
    return { authors: await this.advice.authorsOf(countedOf(await this.info.usedBy(user.id)), { genre, languages, owned }) };
  }

  /** The best of an author come first. */
  async author(user: RequestUser, name: string): Promise<{ name: string; books: ShownBook[] }> {
    const { books } = await this.advice.author(user.id, name);
    const shown = await this.shown(user, books);
    return { name, books: [...shown.values()].sort((a, b) => worthIn(b) - worthIn(a)) };
  }

  async book(user: RequestUser, key: string): Promise<BookPage> {
    const about = await this.advice.about(user.id, askedOf(await this.seen(user, key)));
    const [work, used] = await Promise.all([this.workOf(about.key), this.info.usedBy(user.id)]);
    const [[book], details, alike] = await Promise.all([
      this.shownOf(user, [work], used, []),
      this.advice.details(work, used),
      this.shown(user, about.alike),
    ]);
    const genres = work.genres.map((id) => ({ id, name: genreName(id, work.language) }));
    return { book, text: about.text, genres, pages: about.pages, ratings: details && ratingsIn(details), alike: [...alike.values()] };
  }

  /** What each site says of a book of the library. Null when nobody rated it. */
  async ofLibrary(user: RequestUser, bookId: number): Promise<BookRatings | null> {
    const id = (await this.shelf.worksOf(user, [bookId])).get(bookId);
    if (id === undefined) return null;
    try {
      return ratingsIn(await this.advice.score(user.id, askedOf(await this.workOf(keyOf(id)))));
    } catch (error) {
      if (error instanceof NotFoundException) return null;
      throw error;
    }
  }

  /** What is free comes first. */
  async offers(user: RequestUser, key: string, country: string): Promise<BookOffers> {
    const work = await this.seen(user, key);
    const used = await this.info.usedBy(user.id, country, false);
    const [{ books, audiobooks, isAll }, facts] = await Promise.all([this.advice.offersOf(askedOf(work), used), this.info.facts([work], used)]);
    const free = (facts.get(work.id) ?? []).flatMap(({ source, address }): BookOffer[] => {
      const giver = used.find((each) => each.source.id === source && each.source.isFree)?.source;
      return giver && address ? [{ name: giver.name, address, audio: work.audio, isFree: true, rights: 'Kept' }] : [];
    });
    const sold = (offers: typeof books, audio: boolean) =>
      offers.map(({ name, address, price, rights }): BookOffer => ({ name, address, audio, isFree: false, price, rights }));
    return { offers: [...free, ...sold(books, false), ...sold(audiobooks, true)], isAll };
  }

  async mark(user: RequestUser, key: string, mark: BookMark | null): Promise<void> {
    await this.shelf.mark(user.id, (await this.seen(user, key)).id, mark);
  }

  /** The scores of books of the library, by those that the reader sees now. */
  async scores(user: RequestUser, bookIds: readonly number[]): Promise<LibraryScore[]> {
    const used = await this.info.usedBy(user.id);
    const [works] = await Promise.all([this.shelf.worksOf(user, bookIds), this.shelf.score(user.id, countedOf(used))]);
    const known = await this.works.get([...works.values()]);
    const facts = await this.info.facts([...known.values()], used);
    void this.advice.later([...known.values()], used);
    return bookIds.flatMap((bookId) => {
      const score = scoreOf(marksOf(facts.get(works.get(bookId) ?? 0)));
      return score ? [{ bookId, score: score.score, ratings: score.ratings }] : [];
    });
  }

  genres(language: string): GenreChoice[] {
    return GENRE_IDS.map((id) => ({ id, name: genreName(id, language) }));
  }

  /** As they are for everybody who chose nothing, with the keys of who asks. */
  async sources(user: RequestUser): Promise<RatingSources> {
    const [used, own, library] = await Promise.all([this.info.usedByOwner(), this.info.usedBy(user.id), this.library.state()]);
    const hasKey = new Set(own.filter(({ signedIn }) => signedIn).map(({ source }) => source.id));
    return {
      sources: used
        .filter(({ source }) => (source.kind === 'Ratings' && !source.reactionsOnly) || !!source.lists)
        .map(({ source, on, lists }) => ({
          ...{ id: source.id, name: source.name, isOn: on, rates: source.kind === 'Ratings' && !!source.find, hasLists: !!source.lists },
          ...{ isUnofficial: !!source.askFirst, isForLists: lists, ratesNarration: !!source.narration },
          ...{ needsKey: !!source.needsLogin, hasKey: hasKey.has(source.id) },
        })),
      library,
    };
  }

  /** A key is only for who gave it, the rest for everybody who chose nothing. The library is sorted anew before this ends. */
  async changeSource(user: RequestUser, id: string, { on, lists, token }: Change): Promise<void> {
    const isThere = (await this.info.changeForAll(id, { on, lists })) && (await this.info.change(user.id, id, { token }));
    if (!isThere) throw new NotFoundException('No such source');
    // It is saved, whatever becomes of the scores.
    await this.scoreFor(user.id, (counted) => this.shelf.score(user.id, counted));
  }

  /** Somebody may sort their library by scores before any is shown. */
  @SystemCron('*/5 * * * *')
  async scoreAhead(): Promise<void> {
    if (this.isScoring) return;
    this.isScoring = true;
    try {
      for (const userId of await this.repository.readers()) await this.scoreFor(userId, (counted) => this.shelf.scoreAhead(userId, counted));
    } finally {
      this.isScoring = false;
    }
  }

  private async scoreFor(userId: number, score: (counted: ReturnType<typeof countedOf>) => Promise<void>): Promise<void> {
    try {
      await score(countedOf(await this.info.usedBy(userId)));
    } catch (error) {
      const why = error instanceof Error ? error.name : 'UnknownError';
      this.logger.warn(`[bookduet.scores] [fail] userId=${userId} errorClass=${why} - tried again within five minutes`);
    }
  }

  async choice(userId: number): Promise<WebsiteChoice> {
    const [choice, country] = await Promise.all([this.repository.choice(userId), this.info.homeOf(userId)]);
    return { ...choice, country };
  }

  async choose(userId: number, { showsRatings, country }: { showsRatings?: boolean; country?: string }): Promise<void> {
    if (country) await this.info.settle(userId, country);
    if (showsRatings !== undefined) await this.repository.choose(userId, { showsRatings });
  }

  private async shownOf(user: RequestUser, works: readonly Work[], used: readonly Used[], languages: readonly string[]): Promise<ShownBook[]> {
    const shown = await this.shown(user, await this.advice.known(works, used, languages), works);
    return [...shown.values()];
  }

  /** By their keys, in the same order. */
  private async shown(user: RequestUser, books: readonly KnownBook[], known?: readonly Work[]): Promise<Map<string, ShownBook>> {
    const ids = books.flatMap((book) => idOf(book.key) ?? []);
    const [works, shelf] = await Promise.all([known ? new Map(known.map((work) => [work.id, work])) : this.works.get(ids), this.shelf.of(user, ids)]);
    return new Map(
      books.map((book) => {
        const id = idOf(book.key)!;
        return [book.key, { ...plain(book), genres: works.get(id)?.genres ?? [], ...shelf.get(id) }];
      }),
    );
  }

  private async workOf(key: string): Promise<Work> {
    const id = idOf(key);
    const work = id === null ? undefined : (await this.works.get([id])).get(id);
    if (!work) throw new NotFoundException('There is no such book');
    return work;
  }

  /** A book that no site knows may be from the library of somebody else, or from their phone. */
  private async seen(user: RequestUser, key: string): Promise<Work> {
    const work = await this.workOf(key);
    if (work.known || (await this.shelf.of(user, [work.id])).has(work.id)) return work;
    throw new NotFoundException('There is no such book');
  }
}

const askedOf = ({ id, title, author, language }: Work) => ({ key: keyOf(id), title, author, language });
const ratingsIn = ({ score, ratings, sources }: ScoreDetails): BookRatings => ({ score, ratings, sources });

/** Without what the app finds the reader's own by, and what only its rows tell. */
function plain({ key, title, author, series, number, language, year, cover, score, ratings, audio, minutes }: KnownBook) {
  return { key, title, author, series, number, language, year, cover, score, ratings, audio, minutes };
}

const worthIn = ({ score, ratings }: ShownBook) => (score && ratings ? worthOf({ score, ratings }) : 0);
