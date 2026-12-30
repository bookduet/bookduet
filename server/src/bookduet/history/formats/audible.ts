import { authorOf, dayOf, numberOf, starsOf, titleAndSeries } from '../files/cells';
import { found, type Day, type FoundPast } from '../files/found';
import { bookOf } from '../files/limits';
import type { Row } from '../files/table';
import type { HistoryFormat } from './format';

const MINUTE = 60_000;
/** A day with its hour, or a number. */
const LONGEST_MOMENT = 30;
const SHORTEST_STRETCH = 10_000;
const SHORTEST_BOOK = 5 * MINUTE;
/** The credits are never heard to the end. */
const AS_GOOD_AS_THE_END = 0.95;
const PART = /(?:,| -|:)? Part \d+$/;

const earliest = (a: Day | null, b: Day | null) => (a && b ? (a < b ? a : b) : (a ?? b));
const latest = (a: Day | null, b: Day | null) => (a && b ? (a > b ? a : b) : (a ?? b));
const whole = (text: string) => (/^-?\d+$/.test(text) ? Number(text) : 0);

/** One book, put together from both tables. */
class Heard {
  title = '';
  length = 0;
  private author = '';
  private series: string | null = null;
  private stars: number | null = null;
  private finished = false;
  private finishedOn: Day | null = null;
  private startedOn: Day | null = null;
  private millis = 0;
  private kinds: string[] = [];
  /** An audiobook in parts has the same stretch once for each of them. */
  private readonly stretches = new Set<string>();

  listened(row: Row): void {
    this.title ||= titleAndSeries(row.at('Product Name')).title.replace(PART, '');
    const heard = whole(row.at('Event Duration Milliseconds'));
    const stretch = ['Start Date', 'Start Position Milliseconds', 'End Position Milliseconds']
      .map((column) => row.at(column).slice(0, LONGEST_MOMENT))
      .join(' ');
    if (heard < SHORTEST_STRETCH || this.stretches.has(stretch)) return;
    this.stretches.add(stretch);
    this.millis += heard;
    const day = dayOf(row.at('Start Date'));
    this.startedOn = earliest(this.startedOn, day);
    this.length = Math.max(this.length, whole(row.at('Book Length Milliseconds')));
    if (this.length > SHORTEST_BOOK && whole(row.at('End Position Milliseconds')) >= this.length * AS_GOOD_AS_THE_END) {
      this.finished = true;
      this.finishedOn = latest(this.finishedOn, dayOf(row.at('End Date')) ?? day);
    }
  }

  owned(row: Row): void {
    const { title, series } = titleAndSeries(row.any('Title', 'Product Name'));
    this.title = title;
    this.author = authorOf(row.at('Authors'));
    this.series = /title:([^,;]+)/.exec(row.at('Book Series Info'))?.[1].trim() ?? series;
    this.stars = starsOf(row.any('My Rating: Overall', 'My Rating', 'rating'));
    this.finished ||= ['yes', 'true', '1'].includes(row.any('Is Finished', 'is_finished').toLowerCase());
    this.length = Math.max(this.length, (numberOf(row.any('Length in Minutes', 'length_in_minutes')) ?? 0) * MINUTE);
    this.kinds = row
      .any('Category', 'Categories', 'genre')
      .split(/[,;>]/)
      .map((kind) => kind.trim());
  }

  found(): FoundPast {
    const { title, author, series, startedOn, finishedOn, finished, stars, kinds } = this;
    const minutes = Math.trunc(this.millis / MINUTE) || null;
    return found({ title, author, series, startedOn, finishedOn, finished, opened: finished || minutes !== null, stars, minutes, kinds });
  }
}

/** The Audible part of the file Amazon sends: the library and every stretch of listening. A library.csv also does. */
export const audible: HistoryFormat = {
  id: 'audible',
  buys: true,
  begin: () => {
    const books = new Map<string, Heard>();
    const book = (row: Row) => (row.at('ASIN') ? bookOf(books, row.at('ASIN'), () => new Heard()) : undefined);
    return {
      // By their columns: the names of the files change every few years.
      table: (columns) => {
        if (columns.has('ASIN', 'Event Duration Milliseconds')) {
          return (row) => (/sample/i.test(row.at('Audio Type')) ? undefined : book(row)?.listened(row));
        }
        const isLibrary = columns.has('ASIN') && (columns.has('Is Finished') || columns.has('is_finished'));
        return isLibrary ? (row) => book(row)?.owned(row) : undefined;
      },
      found: () => {
        const real = [...books.values()].filter(({ title, length }) => title && !(length >= 1 && length < SHORTEST_BOOK));
        return books.size > 0 ? real.map((each) => each.found()) : null;
      },
    };
  },
};
