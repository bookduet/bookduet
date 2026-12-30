import type { FoundPast } from '../../files/found';
import { grouped } from '../../files/grouped';
import { bookOf } from '../../files/limits';
import { KindleBook } from './book';
import { KindleTime } from './time';

/** In minutes: less than this is a look into a book. */
const READ = 15;
const BEGUN = 10;

/** Every book of the file, by what Amazon calls it, and what they tell about each other. */
export class KindleBooks {
  readonly time = new KindleTime();
  private readonly books = new Map<string, KindleBook>();

  book(asin: string): KindleBook {
    return bookOf(this.books, asin, () => new KindleBook());
  }

  get isEmpty(): boolean {
    return this.books.size === 0 && this.time.isEmpty;
  }

  found(): FoundPast[] {
    for (const [asin, sittings] of this.time.sittings()) this.book(asin).sittings = sittings;
    const all = [...this.books.values()];
    const series = grouped(
      all.filter((book) => book.series !== null),
      (book) => book.series,
    );
    for (const books of series.values()) {
      nameAuthors(books);
      finishThoseBefore(books);
    }
    return all.filter((book) => book.isRead || book.isBought).map((book) => book.found());
  }
}

/** What was borrowed has no author in any table, but the others of its series may. */
function nameAuthors(series: readonly KindleBook[]): void {
  const authors = new Set(series.map(({ author }) => author).filter(Boolean));
  if (authors.size === 1) for (const book of series) book.by([...authors][0]);
}

/**
 * Kindle marks a book as read only when its very last page was turned. Who read a book and went on to the next one of
 * the series has finished it all the same: on the day they went on, or when they last read it before that.
 */
function finishThoseBefore(series: readonly KindleBook[]): void {
  const byNumber = grouped(series, (book) => book.number);
  for (const book of series.filter((each) => !each.isFinished && each.minutes >= READ)) {
    const [first, last] = book.days ?? [];
    if (!first || !last || book.number === null) continue;
    const next = (byNumber.get(book.number + 1) ?? [])
      .filter((each) => each.isFinished || each.minutes >= BEGUN)
      .flatMap((each) => each.days?.[0] ?? [])
      .filter((day) => day >= first)
      .sort()[0];
    if (next) book.finished(next < last ? next : last);
  }
}
