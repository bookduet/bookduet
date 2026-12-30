import { Injectable, NotFoundException } from '@nestjs/common';

import type { ForYou, KeptOutBooks, Liking, MyTaste, SuggestedBook, TasteChange, Why } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import type { KnownBook } from '../advice/messages';
import { HistoryRepository } from '../history/history.repository';
import { plainText } from '../history/same';
import { Turns } from '../history/turns';
import type { Signal } from '../reading/reading';
import { ReadingService } from '../reading/reading.service';
import { ShelfService } from '../shelf/shelf.service';
import { ShownService } from '../website/shown.service';
import { fromApp } from '../works/genres';
import { authorKey } from '../works/names';
import { idOf, keyOf } from '../works/work';
import { WorksService } from '../works/works.service';
import { MineRepository } from './mine.repository';
import { TasteService } from './taste.service';

const PAGE = 100;
/** Enough to know a reader by. The others are only not suggested. */
const TELLING = 500;
const LIKED = 4;

/** Each once. */
const ours = (likings: readonly Liking[]): Liking[] => [
  ...new Map(
    likings.map(({ kind, name }) => ({ kind, name: kind === 'Genre' ? fromApp(name) : name })).map((each) => [`${each.kind} ${each.name}`, each]),
  ).values(),
];

type Because = Pick<KnownBook, 'key' | 'author' | 'because'>;

/** The taste of a reader of the website: what they said of it, and what their books say. */
@Injectable()
export class MineService {
  constructor(
    private readonly repository: MineRepository,
    private readonly taste: TasteService,
    private readonly reading: ReadingService,
    private readonly history: HistoryRepository,
    private readonly shelf: ShelfService,
    private readonly shown: ShownService,
    private readonly works: WorksService,
    private readonly turns: Turns,
  ) {}

  async of(user: RequestUser): Promise<MyTaste> {
    const [said, histories, keptOut] = await Promise.all([
      ...([this.repository.said(user.id), this.history.all(user.id), this.repository.countOut(user.id)] as const),
    ]);
    return { ...said, histories: histories.filter(({ isDone }) => isDone), keptOut };
  }

  /** The app has names for genres where the website has ids. */
  change(user: RequestUser, { likes, never, ...change }: TasteChange): Promise<void> {
    return this.repository.say(user.id, { ...change, likes: likes && ours(likes), never: never && ours(never) });
  }

  async keptOut(user: RequestUser, { text, skip }: { text?: string; skip: number }): Promise<KeptOutBooks> {
    const words = plainText(text ?? '').split(' ');
    const out = await this.repository.keptOut(user.id);
    const found = out.filter(({ title, author }) => words.every((word) => plainText(`${title} ${author}`).includes(word)));
    const rows = found.slice(skip, skip + PAGE);
    const ids = rows.flatMap(({ workId }) => workId ?? []);
    const [works, shelf] = await Promise.all([this.works.get(ids), this.shelf.of(user, ids)]);
    const books = rows.map(({ workId, past, title, author }) => ({
      ...{ title, author, past: past ?? undefined, key: workId ? keyOf(workId) : undefined },
      ...{ cover: works.get(workId ?? 0)?.cover ?? undefined, bookId: shelf.get(workId ?? 0)?.bookId },
    }));
    return { books, count: found.length };
  }

  /** The reader likes it after all, or read it themselves. */
  async bringBack(user: RequestUser, { key, past }: { key?: string; past?: number }): Promise<void> {
    if (past !== undefined) {
      const isThere = await this.turns.alone(user.id, () => this.history.correct(user.id, past, { counts: true }));
      if (!isThere) throw new NotFoundException('There is no such book');
      return;
    }
    const work = (await this.works.get([idOf(key) ?? 0])).values().next().value;
    if (!work) throw new NotFoundException('There is no such book');
    await this.shelf.mark(user.id, work.id, null);
  }

  /** Suggestions, each with its reason. `mine` for those from the reader's own libraries. */
  async forYou(user: RequestUser, { languages, language, mine }: { languages: string[]; language?: string; mine: boolean }): Promise<ForYou> {
    const { telling, taste } = await this.known(user);
    const within = mine ? { owned: await this.shelf.owned(user), has: (ids: readonly number[]) => this.has(user, ids) } : undefined;
    const { rows } = await this.taste.suggestions(user.id, { taste, languages }, { within, language });
    const shown = await this.shown.books(
      user,
      rows.flatMap(({ books }) => books),
    );
    const liked = await this.likedBy(
      telling,
      rows.flatMap(({ books }) => books),
    );
    return {
      from: telling.length,
      rows: rows
        .map(({ id, kind, about, books }) => ({
          ...{ id, kind, about },
          books: books.flatMap(({ key, author, because, themes }): SuggestedBook[] => {
            const book = shown.get(key)!;
            // One that was begun needs no suggestion.
            return book.state === 'Reading' ? [] : [{ ...book, because, themes, likedByAuthor: liked({ key, author, because }) }];
          }),
        }))
        .filter(({ books }) => books.length > 0),
    };
  }

  /** Why this one book is for the reader. */
  async why(user: RequestUser, key: string, language?: string): Promise<Why> {
    const work = (await this.works.get([idOf(key) ?? 0])).values().next().value;
    if (!work) throw new NotFoundException('There is no such book');
    const { telling, taste } = await this.known(user);
    const { title, author } = work;
    const { rows } = await this.taste.suggestions(user.id, { taste, languages: [], among: [{ title, author, key: keyOf(work.id) }] }, { language });
    // The other rows say only what they are about.
    const row = rows.find(({ kind }) => kind === 'Pick') ?? rows[0];
    const book = row?.books.find((each) => each.key === keyOf(work.id));
    if (!book) return {};
    const { because, themes } = book;
    return { because, themes, likedByAuthor: (await this.likedBy(telling, [book]))(book) };
  }

  /** For a book that is suggested for its author: how many of theirs the reader read and didn't dislike. */
  private async likedBy(signals: readonly Signal[], suggested: readonly Because[]): Promise<(book: Because) => number | undefined> {
    const theirs = signals.filter(({ author, stars, finished }) => author && (stars ? stars >= LIKED : finished));
    const works = await this.works.get([...theirs, ...suggested].flatMap(({ key }) => idOf(key) ?? []));
    // The library and the sites may each write the name in another way.
    const names = ({ key, author }: { key?: string; author: string }) => [works.get(idOf(key) ?? 0)?.authorId, authorKey(author)].filter(Boolean);
    const liked = theirs.map(names);
    return (book) => {
      if (!book.because?.includes(works.get(idOf(book.key) ?? 0)?.author ?? book.author)) return undefined;
      const its = names(book);
      return liked.filter((all) => all.some((name) => its.includes(name))).length || undefined;
    };
  }

  /** What the reader said, and what their books tell. */
  private async known(user: RequestUser) {
    const [said, signals, out] = await Promise.all([
      ...([this.repository.said(user.id), this.reading.signals(user), this.repository.worksOut(user.id)] as const),
    ]);
    const isOut = new Set(out.map(keyOf));
    const telling = signals.filter(({ title, key }) => title && !(key && isOut.has(key)));
    const hidden = [...isOut, ...telling.slice(TELLING).flatMap(({ key }) => key ?? [])];
    const past = telling
      .slice(0, TELLING)
      .map(({ title, author, key, stars, finished, at }) => ({ book: { title, author, key }, stars, finished, at }));
    return { telling, taste: { ...said, past, hidden } };
  }

  private async has(user: RequestUser, ids: readonly number[]): Promise<Set<number>> {
    const shelf = await this.shelf.of(user, ids);
    return new Set([...shelf].filter(([, { bookId }]) => bookId !== undefined).map(([id]) => id));
  }
}
