import { authorOf, dayOfMoment, numberInSeries, titleAndSeries } from '../../files/cells';
import { found, type Day, type FoundPast, type FoundSitting } from '../../files/found';
import type { Row } from '../../files/table';

const MINUTE = 60_000;
const MOST_GENRES = 10;
const LONGEST_GENRE = 100;
/** What Amazon calls the series, behind its name: "Lord of the Rings B0D6W6C3SM". */
const SERIES_NUMBER = /\s+B0[A-Z0-9]{8}$/;
const THE_LAST = /^(.+), (The|A|An)$/;

/** One book, put together from many tables, in whatever order these come. */
export class KindleBook {
  isBought = false;
  author = '';
  isFinished = false;
  private name = '';
  private its: string | null = null;
  private finishedOn: Day | null = null;
  private readonly genres = new Set<string>();
  private all: FoundSitting[] = [];
  private millis = 0;

  /** When it was read and heard. Known only when all tables are read. */
  set sittings(all: FoundSitting[]) {
    this.all = all;
    this.millis = all.reduce((sum, { millis }) => sum + millis, 0);
  }

  get minutes(): number {
    return Math.trunc(this.millis / MINUTE);
  }

  get isRead(): boolean {
    return this.isFinished || this.minutes > 0;
  }

  /** The first and the last day of reading. The sittings are in their order. */
  get days(): [Day, Day] | null {
    const [first, last] = [this.all[0], this.all.at(-1)];
    return first && last ? [dayOfMoment(first.startedAt), dayOfMoment(last.startedAt)] : null;
  }

  /** The title names it as the devices do, and only that has the number. */
  get series(): string | null {
    return titleAndSeries(this.name).series ?? this.its;
  }

  get number(): number | null {
    return numberInSeries(this.name);
  }

  /** Some tables cut long names off. */
  named(name: string): this {
    if (!this.name || (name.length > this.name.length && name.startsWith(this.name))) this.name = name;
    return this;
  }

  by(name: string, lastFirst = false): this {
    this.author ||= authorOf(name, lastFirst);
    return this;
  }

  about(row: Row): void {
    this.by(row.at('Author Name')).by(row.at('Sortable Author Name'), true);
    this.its ??= row.at('Series Title').replace(SERIES_NUMBER, '').replace(THE_LAST, '$2 $1') || null;
    const genre = row.at('Genre');
    if (genre && this.genres.size < MOST_GENRES) this.genres.add(genre.slice(0, LONGEST_GENRE));
    if (/purchase/i.test(row.at('Ownership Type'))) this.isBought = true;
  }

  finished(day: Day | null): void {
    this.isFinished = true;
    if (day && (!this.finishedOn || day > this.finishedOn)) this.finishedOn = day;
  }

  found(): FoundPast {
    // Half of all books are "Literature & Fiction".
    const saysLittle = (genre: string) => Number(genre.includes('Fiction') && genre.includes('Literature'));
    return found({
      title: titleAndSeries(this.name).title,
      author: this.author,
      series: this.series,
      startedOn: (this.isRead && this.days?.[0]) || null,
      finishedOn: this.finishedOn,
      finished: this.isFinished,
      opened: this.isRead,
      minutes: this.minutes || null,
      genres: [...this.genres].sort((a, b) => saysLittle(a) - saysLittle(b)),
      sittings: this.minutes > 0 ? this.all : [],
    });
  }
}
