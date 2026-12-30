import { Injectable } from '@nestjs/common';

import { mainTitlePart } from '../../common/text-match/title-match';
import type { Tx } from '../db/db';
import { genresOf } from './genres';
import {
  authorKey,
  authorSound,
  bareTitle,
  isbnsOf,
  languageOf,
  likeness,
  plainWords,
  sameBook,
  soughtWords,
  titleKey,
  titlesAlike,
  type Likeness,
  type Name,
  type Named,
} from './names';
import { idOf, type Author, type Told, type Work } from './work';
import { WorksRepository, type Candidate, type NewWork } from './works.repository';

/** How a reader's app names a book: also by the key it was given before. */
export interface Asked extends Named {
  key?: string | null;
}

/** A misspelt name must still be this much like the real one. */
const MEANT = 0.6;
const MOST_NAMES = 40;
const MOST_ISBNS = 300;

/** How many books are looked up in one question. */
const AT_ONCE = 1000;

/** Knows which editions and translations are the same work. */
@Injectable()
export class WorksService {
  constructor(private readonly repository: WorksRepository) {}

  /**
   * The work of each book, in the same order. A book nobody asked about before becomes one, so that sites can be asked.
   * Null for a title without a letter or a number in it, which nobody could find again.
   */
  async of(books: readonly Asked[]): Promise<(Work | null)[]> {
    const all: (Work | null)[] = [];
    for (let at = 0; at < books.length; at += AT_ONCE) all.push(...(await this.some(books.slice(at, at + AT_ONCE))));
    return all;
  }

  private async some(books: readonly Asked[]): Promise<(Work | null)[]> {
    const found = await this.look(books);
    const isMissing = (at: number) => found[at] === null && titleKey(books[at].title) !== '';
    if (books.some((_, at) => isMissing(at))) {
      await this.repository.alone(async (tx) => {
        // Someone else may have added them while this waited.
        const missing = [...found.keys()].filter(isMissing);
        const now = await this.look(
          missing.map((at) => books[at]),
          tx,
        );
        const made = new Map<string, { book: Asked; id: number }[]>();
        for (const [order, at] of missing.entries()) {
          const book = books[at];
          const keys = [titleKey(book.title), ...isbnsOf([book.isbn])];
          const same = keys.flatMap((key) => made.get(key) ?? []).find((each) => sameFile(book, each.book) === 'sure');
          const id = now[order] ?? same?.id ?? (await this.create(book, tx));
          found[at] = id;
          for (const key of keys) made.set(key, [...(made.get(key) ?? []), { book, id }]);
        }
      });
    }
    const works = await this.repository.byId(found.flatMap((id) => id ?? []));
    return found.map((id) => works.get(id ?? 0) ?? null);
  }

  /** The works sites know by these names, and how sure that is. Nothing is added. */
  async match(books: readonly Asked[]): Promise<{ work: Work; like: Likeness }[][]> {
    const candidates = await this.candidates(books);
    const works = await this.repository.byId(candidates.flat().map((each) => each.workId));
    return candidates.map((of, at) =>
      of
        .map(({ workId, like }) => ({ work: works.get(workId)!, like }))
        .filter(({ work, like }) => work?.known && like !== 'no')
        .sort(
          (a, b) =>
            Number(b.like === 'sure') - Number(a.like === 'sure') ||
            Number(b.work.author === books[at].author) - Number(a.work.author === books[at].author),
        ),
    );
  }

  /** Takes in what a site told about a book, whoever asked. Gives the id of its work. */
  take(source: string, told: Told): Promise<number> {
    return this.repository.alone(async (tx) => {
      const [name] = told.names;
      const known = async () => (await this.look([{ ...name, isbn: told.isbns?.[0] }, ...told.names.slice(1, 3)], tx)).find((id) => id !== null);
      const id = (await this.repository.bySiteId(source, told.id, tx)) ?? (await known()) ?? (await this.create(name, tx));
      return this.learn(id, source, told, tx);
    });
  }

  /** Takes in what a site told about this work. Gives its id, which is another one when the site shows it to be a work we had. */
  told(workId: number, source: string, told: Told): Promise<number> {
    return this.repository.alone((tx) => this.learn(workId, source, told, tx));
  }

  get(ids: readonly number[]): Promise<Map<number, Work>> {
    return this.repository.byId(ids);
  }

  /** The ids of the works with these keys. */
  async idsOf(keys: readonly string[]): Promise<Set<number>> {
    return new Set(await this.repository.realIds(keys.flatMap((key) => idOf(key) ?? [])));
  }

  async search(text: string, languages: readonly string[], most = 50): Promise<{ works: Work[]; authors: Author[] }> {
    const words = soughtWords(text);
    const authors = onePerAuthor(await this.repository.authorsWith(words, 40)).slice(0, 10);
    const ids = await this.repository.search(
      words,
      authors.map((author) => author.id),
      languages,
      most,
    );
    return { works: await this.inOrder(ids), authors };
  }

  /** Authors with a name close to a misspelt one. */
  async meant(text: string): Promise<Author[]> {
    const last = (name: string) => plainWords(name).at(-1) ?? '';
    const near = (author: Author) => likeness(last(text), last(author.name));
    const sounding = await this.repository.authorsSounding(authorSound(text), 50);
    return onePerAuthor(sounding.filter((author) => near(author) >= MEANT).sort((a, b) => near(b) - near(a) || b.books - a.books)).slice(0, 5);
  }

  async byAuthor(name: string, most = 100): Promise<Work[]> {
    const author = await this.repository.authorNamed(name);
    return author === null ? [] : this.byAuthors([author], most);
  }

  async byAuthors(ids: readonly number[], most: number): Promise<Work[]> {
    return this.inOrder(await this.repository.byAuthors(ids, most));
  }

  async volumes(lastRead: ReadonlyMap<string, number>, most: number): Promise<Work[]> {
    return this.inOrder(await this.repository.volumes(lastRead, most));
  }

  /** The author of each of these names, by its `authorKey`. */
  authorsNamed(names: readonly string[]): Promise<Map<string, number>> {
    return this.repository.authorsNamed(names);
  }

  /** The author somebody means with a whole name or a surname, in any script. Null when it is nobody's. */
  async authorCalled(name: string): Promise<Author | null> {
    const words = plainWords(name);
    const all = await this.repository.authorsWith(soughtWords(name), 20);
    return all.find((author) => authorKey(author.name) === authorKey(name) || plainWords(author.name).at(-1) === words.at(-1)) ?? null;
  }

  async inSeries(name: string, author: string): Promise<Work[]> {
    return this.inOrder(await this.repository.inSeries(titleKey(name), await this.repository.authorNamed(author)));
  }

  async setAlike(workId: number, alike: number[]): Promise<void> {
    await this.repository.change(workId, { alike });
  }

  async inOrder(ids: readonly number[]): Promise<Work[]> {
    const works = await this.repository.byId(ids);
    return [...new Set(ids.flatMap((id) => works.get(id) ?? []))];
  }

  private async look(books: readonly Asked[], tx?: Tx): Promise<(number | null)[]> {
    const keyed = await this.repository.byId(
      books.flatMap((book) => idOf(book.key) ?? []),
      tx,
    );
    const candidates = await this.candidates(books, tx);
    return books.map((book, at) => keyed.get(idOf(book.key) ?? 0)?.id ?? candidates[at].find((each) => each.like === 'sure')?.workId ?? null);
  }

  private async candidates(books: readonly Asked[], tx?: Tx): Promise<{ workId: number; like: Likeness }[][]> {
    const numbered = byKey(
      await this.repository.withIsbns(
        books.flatMap((book) => isbnsOf([book.isbn])),
        tx,
      ),
    );
    const titled = byKey(
      await this.repository.withTitles(
        books.flatMap((book) => titleKeys(book.title)),
        tx,
      ),
    );
    return books.map((book) => {
      const [isbn] = isbnsOf([book.isbn]);
      const byNumber = (numbered.get(isbn) ?? []).map((row) => ({ row, like: sameFile(book, { ...nameOf(row), isbn }, row.authors) }));
      const byTitle = titleKeys(book.title)
        .flatMap((key) => titled.get(key) ?? [])
        // What only a file said is found again by the same words, even when they don't say whose book it is.
        .map((row) => ({
          row,
          like: row.known ? sameBook({ names: [book] }, { names: [nameOf(row)], authors: row.authors }) : sameFile(book, nameOf(row), row.authors),
        }));
      return [...byNumber.filter(({ like }) => like === 'sure'), ...byTitle].map(({ row, like }) => ({ workId: row.workId, like }));
    });
  }

  private async create(book: Asked, tx: Tx): Promise<number> {
    const language = languageOf(book.language);
    const id = await this.repository.create({ title: book.title, author: book.author }, tx);
    await this.repository.addNames(id, [{ title: book.title, author: book.author, language }], tx);
    await this.repository.addIsbns(id, isbnsOf([book.isbn]), tx);
    return id;
  }

  private async learn(asked: number, source: string, told: Told, tx: Tx): Promise<number> {
    const other = await this.repository.bySiteId(source, told.id, tx);
    const here = (await this.repository.byId([asked], tx)).get(asked)!.id;
    const id = other === null ? here : Math.min(other, here);
    if (other !== null && other !== here) await this.repository.merge(id, Math.max(other, here), tx);
    const work = (await this.repository.byId([id], tx)).get(id)!;

    const names = told.names.map((name) => ({ ...name, language: languageOf(name.language) }));
    await this.repository.addSiteId(id, source, told.id, tx);
    await this.repository.addNames(id, names.slice(0, MOST_NAMES), tx);
    await this.repository.addIsbns(id, isbnsOf(told.isbns).slice(0, MOST_ISBNS), tx);
    const authorId = await this.repository.author(names.map((name) => name.author).filter(Boolean), told.authors ?? [], tx);
    await this.repository.change(id, { ...learned(work, told, names), authorId: authorId ?? work.authorId }, tx);
    return id;
  }
}

/** What a site adds to what is known. What an earlier one said stays: it was asked first because it is trusted most. */
function learned(work: Work, told: Told, names: readonly Name[]): NewWork {
  const languages = [told.language, ...(told.languages ?? []), ...names.map((name) => name.language)].flatMap((each) => languageOf(each) ?? []);
  const text = told.text?.text.trim();
  // A file's name for a book gives way to the first site's, and that to the first which knows the language it was written in.
  const better = !work.known || (!work.language && !!languageOf(told.language));
  return {
    known: true,
    title: better ? names[0].title : work.title,
    author: (better && names[0].author) || work.author,
    language: work.language ?? languageOf(told.language),
    languages: [...new Set([...work.languages, ...languages])],
    year: work.year ?? told.year ?? null,
    genres: [...new Set([...work.genres, ...genresOf(told.genres)])].slice(0, 5),
    texts: text && !work.texts[told.text!.language] ? { ...work.texts, [told.text!.language]: text } : work.texts,
    pages: work.pages ?? told.pages ?? null,
    cover: work.cover ?? told.cover ?? null,
    audio: work.audio || !!told.audio,
    minutes: work.minutes ?? told.minutes ?? null,
    ...inSeries(work, told.series),
  };
}

/** Another site's name for a series is added in a language that has none yet. A second series of the book is left out. */
function inSeries(work: Work, series: Told['series']): Partial<NewWork> {
  const names = [series?.name, series?.original].flatMap((name) => name?.trim() || []);
  // Sites don't say in which language a name is, but its letters do.
  const added = names.map((name): [string, string] => [/\p{Script=Cyrillic}/u.test(name) ? 'ru' : 'en', name]);
  const same = names.some((name) => work.seriesKeys.includes(titleKey(name)));
  if (names.length === 0 || (!same && added.every(([language]) => language in work.series))) return {};
  return {
    series: { ...Object.fromEntries(added), ...work.series },
    seriesKeys: [...new Set([...work.seriesKeys, ...names.map(titleKey)])],
    number: work.number ?? series!.number ?? null,
  };
}

const nameOf = (row: Candidate): Name => ({ title: row.title, author: row.authors[0] });

/** Whether two files are the same book: surely so when they say the same, even if that isn't enough to know a book by. */
function sameFile(one: Named, other: Named, spellings: string[] = []): Likeness {
  if (one.author.trim() === other.author.trim() && titlesAlike(one.title, other.title) === 'sure') return 'sure';
  return sameBook({ names: [one], isbns: isbnsOf([one.isbn]) }, { names: [other], authors: spellings, isbns: isbnsOf([other.isbn]) });
}

function byKey(rows: readonly Candidate[]): Map<string, Candidate[]> {
  const groups = new Map<string, Candidate[]>();
  for (const row of rows) groups.set(row.key, [...(groups.get(row.key) ?? []), row]);
  return groups;
}

/** The whole title, and the ones without what is added to it and without its subtitle. */
function titleKeys(title: string): string[] {
  return [...new Set([titleKey(title), titleKey(bareTitle(title)), titleKey(mainTitlePart(title))])].filter(Boolean);
}

function onePerAuthor(authors: readonly Author[]): Author[] {
  return authors.filter((author, at) => authors.findIndex((other) => other.id === author.id) === at);
}
