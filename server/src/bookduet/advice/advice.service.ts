import { Injectable, Logger, NotFoundException } from '@nestjs/common';

import type { Change, Used } from '../info/choices.service';
import { answers, countryOf, InfoService } from '../info/info.service';
import type { Fact } from '../info/info.repository';
import type { FoundOffer } from '../info/info-source';
import type { Counted, Order } from '../score/order';
import { narrationScore, onOurScale, scoreOf, TYPICAL, type Mark } from '../score/score';
import { forChildren, genreName, genreOf } from '../works/genres';
import { isbnsOf, languageOf, searchedBy } from '../works/names';
import { keyOf, otherNames, seriesOf, shownName, type Author, type Work } from '../works/work';
import { WorksService, type Asked } from '../works/works.service';
import { AdviceRepository, type Wish } from './advice.repository';
import { Kept } from './kept';
import {
  said,
  type About,
  type BookList,
  type Found,
  type InfoSourceShown,
  type KnownAuthor,
  type KnownBook,
  type Matches,
  type Offer,
  type ScoreDetails,
  type Scores,
  type Sites,
} from './messages';

const MOST_BEST = 100;
const MOST_AUTHORS = 100;
/** So few titles of a history are looked up while the reader waits. More are looked up one after the other, and the app asks again. */
const LOOKED_UP_AT_ONCE = 5;

export interface BestAsked {
  genre?: string;
  order: Order;
  from?: string;
  languages: string[];
  atLeast: number;
  audio: boolean;
  skip: number;
}

/** Answers the app from what is known of books: whose work it is, what the sites say, and our score of that. */
@Injectable()
export class AdviceService {
  private readonly logger = new Logger(AdviceService.name);
  private readonly kept = new Kept();

  constructor(
    private readonly works: WorksService,
    private readonly info: InfoService,
    private readonly repository: AdviceRepository,
  ) {}

  /** From what is known now. With [look] the rest is looked up after the answer. */
  async scores(userId: number, books: readonly Asked[], look = true): Promise<Scores> {
    const [works, used] = await Promise.all([this.works.of(books), this.info.usedBy(userId)]);
    const there = works.flatMap((work) => work ?? []);
    const facts = await this.info.facts(there, used);
    const busy = look ? await this.later(there, used) : new Set<number>();
    const settled = await this.info.settled(there, used);
    const placesOf = (some: Set<number>) => works.flatMap((work, at) => (work && some.has(work.id) ? at : []));
    return {
      looking: placesOf(busy),
      settled: placesOf(settled),
      scores: works.map((work) => {
        const score = work && scoreOf(marksOf(facts.get(work.id)));
        return score && { key: keyOf(work.id), score: score.score, ratings: score.ratings };
      }),
    };
  }

  async score(userId: number, book: Asked): Promise<ScoreDetails> {
    const used = await this.info.usedBy(userId);
    const work = await this.opened(book, used);
    const [facts, narrations] = await Promise.all([this.info.facts([work], used), this.info.narrations(work.id, used)]);
    const rated = facts.get(work.id)!.filter((fact) => fact.value !== null);
    const score = scoreOf(marksOf(rated));
    if (!score) throw new NotFoundException('Nobody rated this book yet');
    const names = new Map(used.map(({ source }) => [source.id, source.name]));
    return {
      key: keyOf(work.id),
      score: score.score,
      ratings: score.ratings,
      typical: TYPICAL,
      sources: rated
        .sort((a, b) => b.ratings - a.ratings)
        .map((fact) => {
          const [mark] = marksOf([fact]);
          const { value, outOf, ratings } = mark;
          return said({
            id: fact.source,
            name: names.get(fact.source),
            value: hundredths(value),
            outOf,
            ratings,
            ours: onOurScale(mark),
            address: fact.address,
          });
        }),
      narrations: narrations
        .sort((a, b) => b.ratings - a.ratings)
        .flatMap((each) => {
          const { narrator, ratings, minutes, shop } = each;
          const heard = narrationScore(each);
          return heard === null ? [] : [said({ narrator, score: heard, ratings, minutes, shop })];
        }),
    };
  }

  /** What each site says of a book, and why one doesn't. With [again] those without a rating are asked once more. */
  async sites(userId: number, book: Asked, again: boolean): Promise<Sites> {
    const used = await this.info.usedBy(userId);
    let [work] = await this.works.of([book]);
    if (!work) throw new NotFoundException('No book is called that');
    if (again) {
      await this.info.open(withIsbn(work, book), used, true);
      work = (await this.works.get([work.id])).get(work.id)!;
    }
    const told = await this.info.told(work, used);
    return { sites: told.map(({ source, reply, fact }) => said({ id: source.id, name: source.name, reply, at: fact?.at.getTime() })) };
  }

  async about(userId: number, book: Asked): Promise<About> {
    const used = await this.info.usedBy(userId);
    const work = await this.opened(book, used);
    const alike = await this.info.alike(work, used);
    const language = languageOf(book.language) ?? work.language;
    return said({
      key: keyOf(work.id),
      text: work.texts[language ?? ''] ?? work.texts[work.language ?? ''] ?? Object.values(work.texts)[0],
      genres: work.genres.map((genre) => genreName(genre, language)),
      pages: work.pages,
      year: work.year,
      language: work.language,
      alike: await this.known(alike, used, language ? [language] : []),
    });
  }

  async search(userId: number, text: string, country: string | undefined, languages: readonly string[]): Promise<Found> {
    const used = await this.info.usedBy(userId, country);
    const all = await this.info.search({ text }, used);
    const isEmpty = (found: { works: Work[]; authors: Author[] }) => found.works.length === 0 && found.authors.length === 0;
    let found = await this.works.search(text, languages);
    // "Nothing" would be wrong while a slow site is still looking.
    if (!all && isEmpty(found)) {
      await this.info.search({ text }, used);
      found = await this.works.search(text, languages);
    }
    const { works, authors } = found;
    void this.later(works, used);
    return {
      books: await this.known(works, used, languages),
      authors: await this.knownAuthors(authors, used),
      meant: isEmpty(found) ? await this.knownAuthors(await this.works.meant(text), used) : [],
    };
  }

  async best(userId: number, asked: BestAsked): Promise<BookList> {
    const used = await this.info.usedBy(userId);
    const counted = countedOf(used).filter((each) => !asked.from || each.source === asked.from);
    const genre = asked.genre ? genreOf(asked.genre) : null;
    const { order, languages, atLeast, audio, skip } = asked;
    // A genre nobody has heard of has no books, rather than those of all.
    const none = asked.genre && !genre;
    const wish = { order, genre, languages, atLeast, audio, skip };
    const { ids, count } = none ? { ids: [], count: 0 } : await this.bestOf(counted, wish);
    const books = await this.known(await this.works.inOrder(ids), used, languages, counted);
    return { id: order, name: asked.genre ?? '', books, count };
  }

  bestOf(counted: readonly Counted[], wish: Wish): Promise<{ ids: number[]; count: number }> {
    return this.kept.get(['best', counted, wish], () => this.repository.best(counted, wish, MOST_BEST));
  }

  async authors(userId: number, asked: string | undefined): Promise<{ authors: KnownAuthor[] }> {
    const counted = countedOf(await this.info.usedBy(userId));
    const genre = asked ? genreOf(asked) : null;
    if (asked && !genre) return { authors: [] };
    return { authors: await this.kept.get(['authors', counted, genre], () => this.repository.authors(counted, genre, MOST_AUTHORS)) };
  }

  async author(userId: number, name: string): Promise<{ name: string; books: KnownBook[] }> {
    const used = await this.info.usedBy(userId);
    await this.info.search({ author: name }, used);
    const works = await this.works.byAuthor(name);
    void this.later(works, used);
    return { name, books: await this.known(works, used, languagesOf(name)) };
  }

  async series(userId: number, name: string, author: string): Promise<{ name: string; author: string; books: KnownBook[] }> {
    const used = await this.info.usedBy(userId);
    await this.info.search({ text: `${name} ${author}` }, used);
    // Few sites tell a series before they are asked for the book itself.
    void this.later(await this.works.byAuthor(author), used);
    const works = await this.works.inSeries(name, author);
    return { name, author, books: await this.known(works, used, languagesOf(name)) };
  }

  async bestsellers(userId: number, country: string): Promise<{ lists: BookList[] }> {
    const used = await this.info.usedBy(userId, country);
    const lists = await this.info.lists(used);
    const works = await this.works.get(lists.flatMap((list) => list.works));
    void this.later([...new Set(works.values())], used);
    return {
      lists: await Promise.all(
        lists.map(async ({ source, id, name, at, works: ids }) => {
          const books = await this.known([...new Set(ids.flatMap((each) => works.get(each) ?? []))], used, []);
          return { id: `${source}-${id}`, name, updatedAt: at.getTime(), count: books.length, books };
        }),
      ),
    };
  }

  async offers(userId: number, book: Asked, country: string, shops: readonly string[]): Promise<{ books: Offer[]; audiobooks: Offer[] }> {
    const used = await this.info.usedBy(userId, country);
    const [work] = await this.works.of([book]);
    if (!work) return { books: [], audiobooks: [] };
    // The shops are searched for the title the reader sees.
    const mine = { ...withIsbn(work, book), title: book.title, author: book.author || work.author, language: languageOf(book.language) };
    const all = await this.info.offers(mine, used, shops);
    const those = (audio: boolean) => all.filter((offer) => !!offer.audio === audio).map((offer) => said<FoundOffer>({ ...offer, audio: undefined }));
    return { books: those(false), audiobooks: those(true) };
  }

  /** Which works the books of a reading history are. */
  async match(userId: number, books: readonly Asked[]): Promise<Matches> {
    const used = await this.info.usedBy(userId);
    let found = await this.works.match(books);
    const unknown = [...books.keys()].filter((at) => found[at].length === 0);
    const waiting = new Set<number>();
    if (unknown.length > LOOKED_UP_AT_ONCE) {
      const works = await this.works.of(unknown.map((at) => books[at]));
      const busy = await this.later(
        works.flatMap((work) => work ?? []),
        used,
      );
      for (const [order, at] of unknown.entries()) if (busy.has(works[order]?.id ?? 0)) waiting.add(at);
    } else if (unknown.length > 0) {
      const search = async (at: number) => {
        const names = searchedBy([books[at]]);
        const all = await Promise.all(names.map(({ title, author }) => this.info.search({ text: `${title} ${author}` }, used)));
        if (all.includes(false)) waiting.add(at);
      };
      await Promise.all(unknown.map(search));
      found = await this.works.match(books);
    }
    const best = found.map((likely) => likely.at(0));
    const works = best.flatMap((each) => each?.work ?? []);
    const known = new Map((await this.known(works, used, [])).map((book, at) => [works[at].id, book]));
    return {
      matches: best.map((each, at) => {
        if (each) return { book: known.get(each.work.id), sure: each.like === 'sure' };
        return waiting.has(at) ? { sure: false, waiting: true } : { sure: false };
      }),
    };
  }

  async sources(userId: number): Promise<{ sources: InfoSourceShown[] }> {
    const used = await this.info.usedBy(userId);
    return {
      sources: used.flatMap(({ source, on, signedIn, lists }) => {
        const { id, name, kind, askFirst, narration, reactionsOnly, needsLogin, countries } = source;
        if (kind === 'Facts') return [];
        const yes = (is: unknown) => (is ? true : undefined);
        return said<InfoSourceShown>({
          ...{ id, name, kind, on, unofficial: yes(askFirst), narration: yes(narration), reactionsOnly: yes(reactionsOnly) },
          ...{ needsLogin: yes(needsLogin), signedIn: yes(signedIn), lists: yes(askFirst && lists), countries: countries && [...countries] },
        });
      }),
    };
  }

  async change(userId: number, source: string, change: Change): Promise<void> {
    if (!(await this.info.change(userId, source, change))) throw new NotFoundException('No such source');
  }

  /** The work of the book a reader has open, once the sites had time to say something about it. */
  private async opened(book: Asked, used: readonly Used[]): Promise<Work> {
    const [work] = await this.works.of([book]);
    if (!work) throw new NotFoundException('No book is called that');
    await this.info.open(withIsbn(work, book), used);
    return (await this.works.get([work.id])).get(work.id)!;
  }

  /** As the app shows them, to a reader of these languages. */
  async known(works: readonly Work[], used: readonly Used[], languages: readonly string[], only?: readonly Counted[]): Promise<KnownBook[]> {
    const facts = await this.info.facts(works, used);
    const shops = used.filter(({ source }) => source.kind === 'Shop').map(({ source }) => source);
    return works.map((work) => {
      const counted = facts.get(work.id)!.filter((fact) => !only || only.some((each) => each.source === fact.source));
      const score = scoreOf(marksOf(counted));
      const shown = shownName(work, languages);
      const { title, author, language } = shown;
      const names = otherNames(work, shown);
      const sold = shops.filter((shop) => work.ids.some((each) => each.source === shop.id)).map((shop) => shop.name);
      const { number, year, cover, minutes } = work;
      return said<KnownBook>({
        ...{ key: keyOf(work.id), title, author, series: seriesOf(work, language), number, language: language ?? work.language, year, cover },
        ...{ score: score?.score, ratings: score?.ratings, audio: work.audio || undefined, minutes, shops: sold.length > 0 ? sold : undefined },
        ...{ names: names.length > 0 ? names : undefined, children: forChildren(work) || undefined },
      });
    });
  }

  private async knownAuthors(authors: readonly Author[], used: readonly Used[]): Promise<KnownAuthor[]> {
    const scores = await this.repository.authorScores(
      countedOf(used),
      authors.map((author) => author.id),
    );
    return authors.map(({ id, name, books }) => said<KnownAuthor>({ name, books, score: scores.get(id) }));
  }

  /** Asks the sites that allow it, without waiting for them. Gives the works they are still asked about. */
  later(works: readonly Work[], used: readonly Used[]): Promise<Set<number>> {
    return this.info.later(works, used).catch((error: unknown) => {
      this.logger.warn(`[bookduet.background] [fail] errorClass=${error instanceof Error ? error.name : 'UnknownError'} - not started`);
      return new Set<number>();
    });
  }
}

export function marksOf(facts: readonly Fact[] = []): Mark[] {
  return facts.flatMap(({ source, value, outOf, ratings }) => (value === null || outOf === null ? [] : [{ source, value, outOf, ratings }]));
}

/** Whose ratings make this reader's scores. */
export function countedOf(used: readonly Used[]): Counted[] {
  return used.filter(answers).map((each) => ({ source: each.source.id, country: countryOf(each) }));
}

/** The number of the reader's own edition first: some sites are asked for one only. */
function withIsbn(work: Work, book: Asked): Work {
  return { ...work, isbns: [...new Set([...isbnsOf([book.isbn]), ...work.isbns])] };
}

/** Who writes a name in Russian letters reads Russian titles. */
const languagesOf = (name: string) => (/\p{Script=Cyrillic}/u.test(name) ? ['ru'] : []);
const hundredths = (value: number) => Math.round(value * 100) / 100;
