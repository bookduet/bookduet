import { Injectable } from '@nestjs/common';

import { AdviceService, countedOf, marksOf } from '../advice/advice.service';
import { Kept } from '../advice/kept';
import { said, type KnownBook, type Row, type Suggestions } from '../advice/messages';
import type { Used } from '../info/choices.service';
import { answers, InfoService } from '../info/info.service';
import { CAUTION, scoreOf, stepsOf } from '../score/score';
import type { Owned } from '../shelf/owned';
import { genreOf } from '../works/genres';
import { authorKey, languageOf, plainWords, sameAuthor, titleKey, titlesAlike } from '../works/names';
import type { Work } from '../works/work';
import { WorksService, type Asked } from '../works/works.service';
import { onlyNext, type Taste } from './mix';
import { becauseIn, likedAuthors, likedGenres, rowsOf, themesIn, usualGenres, type Book, type Planned } from './rows';
import type { NamedDto, PastDto, SuggestionsAskedDto } from './taste.dto';
import { TasteRepository } from './taste.repository';
import { genresSaid, hasTheme, weightOf } from './words';

/** As the app has it before the reader changes it. */
const POPULAR = 2;
const FROM_GENRES = 5;
const MOST_AUTHORS = 25;
const MOST_BY_AUTHORS = 800;
const MOST_VOLUMES = 1000;
/** Of so many books the reader liked, sites are asked for others like it while the reader waits. */
const LOOKED_UP = 8;
/** What a genre says that the reader chose, or wrote of, beside all they read, which is 1. */
const [CHOSEN, WRITTEN] = [0.5, 0.25];

/** What a reader named as liked, or as not wanted. */
interface Named {
  genres: Set<string>;
  authors: { id: string; name: string }[];
  themes: Set<string>;
}

/** A book of the reader: which work it is, and what their app says of it. */
type Own = Omit<PastDto, 'book'> & { work: Work; called: Asked };

/** The app asks without these. */
export interface Wish {
  /** Only from the libraries that the reader sees. */
  within?: { owned: Owned; has: (ids: readonly number[]) => Promise<ReadonlySet<number>> };
  /** Of the genres' names. */
  language?: string;
}

/** Suggests books from what the app tells of the reader's taste. Nothing of that is kept here. */
@Injectable()
export class TasteService {
  private readonly kept = new Kept();

  constructor(
    private readonly works: WorksService,
    private readonly info: InfoService,
    private readonly advice: AdviceService,
    private readonly repository: TasteRepository,
  ) {}

  async suggestions(
    userId: number,
    asked: Omit<SuggestionsAskedDto, 'country'> & { country?: string },
    { within, language }: Wish = {},
  ): Promise<Suggestions> {
    const { taste: told, country, among } = asked;
    const languages = [...new Set(asked.languages.flatMap((each) => languageOf(each) ?? []))];
    const used = await this.info.usedBy(userId, country);
    const past = await this.ownOf(told.past ?? []);
    const own = among && (await this.ownOf(among.map((book) => ({ book }))));
    const [likes, never] = [await this.named(told.likes), await this.named(told.never)];
    const [hidden, usual] = await Promise.all([this.works.idsOf(told.hidden ?? []), this.kept.get('genres', () => this.repository.genres())]);
    const isRead = ({ stars, finished, work }: Own) => !!stars || !!finished || hidden.has(work.id);
    const read = past.filter(isRead).map(({ work }) => work);
    const written = genresSaid(told.words ?? '');
    for (const genre of written.never) never.genres.add(genre);

    const tasteFrom = (books: ReadonlyMap<number, Book>): Taste<Book> => ({
      // What the reader hid isn't their taste, even when they read it.
      past: past
        .map((each) => ({ book: books.get(each.work.id)!, weight: hidden.has(each.work.id) ? 0 : weightOf(each) }))
        .filter(({ weight }) => weight !== 0),
      genres: new Map([...written.likes.map((genre) => [genre, WRITTEN] as const), ...[...likes.genres].map((genre) => [genre, CHOSEN] as const)]),
      authors: new Set(likes.authors.map(({ id }) => id)),
      themes: likes.themes,
      popular: told.popular ?? POPULAR,
    });
    const known = past.map(({ work }) => work);
    const called = new Map([...past, ...(own ?? [])].map((each) => [each.work.id, each.called]));
    const books = (works: readonly Work[], listed?: ReadonlySet<number>) => this.booksOf(works, { called, themes: likes.themes, used, listed });

    const { works, listed } = own
      ? { works: own.map(({ work }) => work), listed: undefined }
      : await this.pool(tasteFrom(await books(known)), { usual, used, languages, read, within });
    // The next volume may be one the reader doesn't have. Then a later one isn't.
    const missing = own || within ? await this.volumesOf(works, read) : [];
    // Those of the reader last: by now they know what is like them.
    const all = await books([...works, ...missing, ...known], listed);
    const gone = past.filter((each) => !own || isRead(each)).map(({ work }) => all.get(work.id)!);
    const isWanted = wanted({ gone, hidden, never, languages });
    const there = [...new Set(works.map((work) => all.get(work.id)!))];
    const taste = tasteFrom(all);
    const rows = rowsOf({
      taste,
      usual,
      choices: onlyNext(
        there.filter(isWanted),
        [...there, ...missing.map((work) => all.get(work.id)!)],
        read.map((work) => all.get(work.id)!),
      ),
      waiting: past
        .filter((each) => !isRead(each))
        .map(({ work }) => all.get(work.id)!)
        .filter(wanted({ gone: [], hidden, never, languages: [] })),
      readAt: new Map(past.map(({ work, at }) => [work.id, at ?? 0])),
      own: !!own || !!within,
      language,
    });
    const shown = await this.shown(rows, used, languages, language);
    void this.advice.later([...new Set([...known, ...works.filter((work) => own || shown.ids.has(work.id))])], used);
    return { rows: shown.rows, ...(written.likes.length > 0 ? { genres: written.likes } : {}) };
  }

  private async ownOf(books: readonly PastDto[]): Promise<Own[]> {
    const works = await this.works.of(books.map(({ book }) => book));
    return books.flatMap(({ book, ...said }, at) => (works[at] ? [{ ...said, work: works[at], called: book }] : []));
  }

  private async named(all: readonly NamedDto[] = []): Promise<Named> {
    const named: Named = { genres: new Set(), authors: [], themes: new Set() };
    const authors = await this.works.authorsNamed(all.flatMap(({ kind, name }) => (kind === 'Author' ? [name] : [])));
    for (const { kind, name } of all) {
      if (kind === 'Author') {
        // One that no site told of yet goes by the name, as in `booksOf`. A name without a letter is nobody's.
        const id = authors.get(authorKey(name)) ?? (await this.works.authorCalled(name))?.id ?? authorKey(name);
        if (id) named.authors.push({ id: String(id), name });
        continue;
      }
      const genre = kind === 'Genre' ? genreOf(name) : null;
      if (genre) named.genres.add(genre);
      // A genre the sites have no name for may still be in what a book is about.
      else named.themes.add(name);
    }
    return named;
  }

  /** Where to look for books: in the genres and by the authors the reader likes, among those like what they liked, and in the lists. */
  private async pool(
    taste: Taste<Book>,
    {
      usual,
      used,
      languages,
      read,
      within,
    }: Pick<Wish, 'within'> & {
      usual: ReadonlyMap<string, number>;
      used: readonly Used[];
      languages: readonly string[];
      read: readonly Work[];
    },
  ) {
    const counted = countedOf(used);
    const best = (genre: string | null, order: 'loved' | 'gems' = 'loved') =>
      this.advice.bestOf(counted, { order, genre, languages, atLeast: 0, audio: false, skip: 0, owned: within?.owned });
    const liked = likedGenres(taste, usual).slice(0, FROM_GENRES);
    const genres = liked.length > 0 ? liked : usualGenres(usual);
    // Who wants fewer popular books gets to see those that few people know.
    const orders = taste.popular < POPULAR ? (['loved', 'gems'] as const) : (['loved'] as const);
    const authors = likedAuthors(taste).slice(0, MOST_AUTHORS).map(Number).filter(Number.isInteger);
    const loved = taste.past.filter(({ weight }) => weight > 0).sort((a, b) => b.weight - a.weight);
    const [{ lists }, byGenre, byAuthors, alike] = await Promise.all([
      this.info.lists(used),
      Promise.all([best(null), ...genres.flatMap((genre) => orders.map((order) => best(genre, order)))]),
      this.works.byAuthors(authors, MOST_BY_AUTHORS),
      Promise.all(
        loved.slice(0, LOOKED_UP).map(async ({ book }) => (book.work.alike = (await this.info.alike(book.work, used)).map(({ id }) => id))),
      ),
    ]);
    const known = loved.slice(LOOKED_UP).flatMap(({ book }) => book.alike);
    const listed = new Set(lists.flatMap((list) => list.works));
    const ids = new Set([...byGenre.flatMap((list) => list.ids), ...alike.flat(), ...known, ...listed]);
    const works = [...(await this.works.inOrder([...ids])), ...byAuthors];
    // The volume that comes next may not be among them.
    const all = [...works, ...(await this.volumesOf([...works, ...read], read))];
    const there = within && (await within.has(all.map(({ id }) => id)));
    return { works: there ? all.filter(({ id }) => there.has(id)) : all, listed };
  }

  /** Volumes of the series these works are in, first those nearest to the last one that was read. */
  private volumesOf(works: readonly Work[], read: readonly Work[]): Promise<Work[]> {
    const last = new Map(works.flatMap((work) => work.seriesKeys.map((key) => [key, 0])));
    for (const { seriesKeys, number } of read) for (const key of seriesKeys) if (last.has(key)) last.set(key, Math.max(last.get(key)!, number ?? 0));
    return this.works.volumes(last, MOST_VOLUMES);
  }

  /** What there is to know of these works to choose among them. */
  private async booksOf(works: readonly Work[], { called, themes, used, listed }: Knowing): Promise<Map<number, Book>> {
    const counted = countedOf(used);
    const [facts, crowds, authors] = await Promise.all([
      this.info.facts(works, used),
      this.kept.get(['crowds', counted], () => this.repository.crowds(counted)),
      this.works.authorsNamed(works.flatMap((work) => (work.authorId ? [] : work.author))),
    ]);
    const series = oneNamePerSeries(works);
    // What one site's readers liked too is only for those who use that site.
    const knowsAlike = used.some((each) => answers(each) && !!each.source.alike);
    return new Map(
      works.map((work) => {
        const told = facts.get(work.id) ?? [];
        const steps = told.flatMap(({ source, readers, ratings }) => {
          const crowd = crowds.get(source);
          return crowd && (readers || ratings) ? stepsOf({ readers: readers || ratings, ...crowd }) : [];
        });
        // Fewer read what no site counts than read a usual book.
        const step = steps.length > 0 ? steps.reduce((sum, each) => sum + each, 0) / steps.length : -1;
        const author = String(work.authorId ?? authors.get(authorKey(work.author)) ?? authorKey(work.author));
        const words = themes.size > 0 ? textOf(work) : [];
        const score = scoreOf(marksOf(told));
        const book: Book = {
          ...{
            id: work.id,
            work,
            called: called.get(work.id) ?? null,
            author,
            number: work.number,
            genres: work.genres,
            pages: work.pages,
            alike: (knowsAlike && work.alike) || [],
          },
          series: work.seriesKeys.length > 0 ? `${series.get(work.seriesKeys[0])}|${author}` : null,
          themes: [...themes].filter((theme) => hasTheme(theme, words)),
          readers: listed?.has(work.id) ? Math.max(step, 1) : step,
          safe: score?.safe ?? -CAUTION,
          rated: score,
        };
        return [work.id, book];
      }),
    );
  }

  private async shown(planned: readonly Planned[], used: readonly Used[], languages: readonly string[], language?: string) {
    const books = [...new Map(planned.flatMap((row) => row.books.map(({ book }) => [book.id, book]))).values()];
    const known = await this.advice.known(
      books.map(({ work }) => work),
      used,
      languages,
    );
    const shown = new Map(books.map(({ id, called }, at) => [id, { ...known[at], ...(called && { title: called.title, author: called.author }) }]));
    return {
      ids: new Set(shown.keys()),
      rows: planned.map((row): Row => ({
        ...row,
        books: row.books.map((each) => {
          const [because, themes] = [becauseIn(row, each), themesIn(each, language)];
          return said<KnownBook>({ ...shown.get(each.book.id)!, because: orNothing(because), themes: orNothing(themes) });
        }),
      })),
    };
  }
}

interface Knowing {
  called: ReadonlyMap<number, Asked>;
  themes: ReadonlySet<string>;
  used: readonly Used[];
  /** Those on a list of bestsellers, so that many read them now. */
  listed?: ReadonlySet<number>;
}

/** Whether a book may be suggested at all. */
function wanted({ gone, hidden, never, languages }: { gone: Book[]; hidden: Set<number>; never: Named; languages: readonly string[] }) {
  const ids = new Set([...gone.map(({ id }) => id), ...hidden]);
  // Sites don't always see that two books are the same.
  const nameOf = (book: Book) => `${titleKey(book.work.title)}|${book.author}`;
  const titles = new Map<string, string[]>();
  for (const book of gone) titles.set(nameOf(book), [...(titles.get(nameOf(book)) ?? []), book.work.title]);
  // Volumes may differ only in brackets, which `titleKey` leaves out.
  const isGone = (book: Book) => ids.has(book.id) || !!titles.get(nameOf(book))?.some((title) => titlesAlike(title, book.work.title) === 'sure');
  const authors = new Set(never.authors.map(({ id }) => id));
  const themes = [...never.themes];
  const isBy = (work: Work, name: string) =>
    [work.author, ...work.names.map(({ author }) => author)].some((author) => author && sameAuthor(author, name) !== 'no');
  return (book: Book) => {
    const { work } = book;
    if (isGone(book) || authors.has(book.author)) return false;
    if (languages.length > 0 && work.languages.length > 0 && !work.languages.some((each) => languages.includes(each))) return false;
    if (book.genres.some((genre) => never.genres.has(genre)) || never.authors.some(({ name }) => isBy(work, name))) return false;
    const words = themes.length > 0 ? textOf(work) : [];
    return !themes.some((theme) => hasTheme(theme, words));
  };
}

/** A series has a name in each language, and some books know only one of them. */
function oneNamePerSeries(works: readonly Work[]): Map<string, string> {
  const names = new Map<string, string>();
  for (const { seriesKeys } of works) {
    const name = seriesKeys.map((key) => names.get(key)).find(Boolean) ?? seriesKeys[0];
    for (const key of seriesKeys) names.set(key, name);
  }
  return names;
}

const textOf = (work: Work) => plainWords([...work.names.map(({ title }) => title), work.title, ...Object.values(work.texts)].join(' '));
const orNothing = <T>(all: T[]) => (all.length > 0 ? all : undefined);
