import type { Day } from '../history/files/found';

// The reader's own days. The app counts the same way in Habit.kt and in the sums of Stats.kt.

export interface Sitting {
  /** The book, as `Reading` in reading.ts names it. */
  book: string;
  source: string;
  startedAt: number;
  endedAt: number;
  /** Without the pauses. */
  millis: number;
  heard: boolean;
  /** How many pages were turned, when that is known. */
  pages?: number;
}

/** The part of a sitting that is in one day. */
export interface Part extends Sitting {
  day: Day;
}

const HOUR = 3_600_000;
const DAY = 24 * HOUR;

/** The days of somebody who lives there. */
export class Zone {
  private readonly format: Intl.DateTimeFormat;
  /** How far the clock is ahead, by the quarter of an hour: no clock is ever put forward in between. */
  private readonly ahead = new Map<number, number>();

  constructor(name: string) {
    this.format = new Intl.DateTimeFormat('en-GB', { timeZone: name, hourCycle: 'h23', ...parts });
  }

  dayOf(at: number): Day {
    return new Date(at + this.aheadAt(at)).toISOString().slice(0, 10);
  }

  /** The first moment of the day after the one that this moment is in. */
  nextDay(at: number): number {
    const ahead = this.aheadAt(at);
    const midnight = (Math.floor((at + ahead) / DAY) + 1) * DAY;
    // The clocks may be changed in the meantime.
    return midnight - this.aheadAt(midnight - ahead);
  }

  private aheadAt(at: number): number {
    const quarter = Math.floor(at / (HOUR / 4));
    let ahead = this.ahead.get(quarter);
    if (ahead === undefined) {
      const start = quarter * (HOUR / 4);
      const { year, month, day, hour, minute } = Object.fromEntries(this.format.formatToParts(start).map(({ type, value }) => [type, Number(value)]));
      ahead = Date.UTC(year, month - 1, day, hour, minute) - start;
      this.ahead.set(quarter, ahead);
    }
    return ahead;
  }
}

const parts = { year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric' } as const;

export function isZone(name: string): boolean {
  try {
    return !!new Zone(name);
  } catch {
    return false;
  }
}

/** The sittings by day. One that goes past midnight is shared out by the clock, as nobody knows when its pauses were. */
export function byDay(sittings: readonly Sitting[], zone: Zone): Part[] {
  return sittings.flatMap((sitting) => {
    const days: Part[] = [];
    const { startedAt, endedAt, millis, pages, ...rest } = sitting;
    for (let from = startedAt; from < endedAt;) {
      const to = Math.min(endedAt, zone.nextDay(from));
      const share = (to - from) / (endedAt - startedAt);
      days.push({
        ...rest,
        day: zone.dayOf(from),
        startedAt: from,
        endedAt: to,
        millis: millis * share,
        ...(pages !== undefined && { pages: pages * share }),
      });
      from = to;
    }
    return days;
  });
}

/** From how many minutes a day counts, and how many days of a week may be missed: as the app has it. */
const [COUNTS_FROM, REST_DAYS] = [5 * 60_000, 2];
/** 5 January 1970 was a Monday. */
const weekOf = (day: number) => Math.floor((day - 4) / 7);
export const numberOf = (day: Day) => Date.parse(day) / DAY;
export const dayAt = (number: number): Day => new Date(number * DAY).toISOString().slice(0, 10);

/**
 * Days in a row until today, and the most there ever were. Days of rest don't count and don't end the row, and today
 * isn't missed until it is over.
 */
export function streakIn(parts: readonly Part[], today: Day): { now: number; best: number } {
  const time = new Map<Day, number>();
  for (const { day, millis } of parts) time.set(day, (time.get(day) ?? 0) + millis);
  const days = [...time]
    .filter(([, millis]) => millis >= COUNTS_FROM)
    .map(([day]) => numberOf(day))
    .sort((a, b) => a - b);
  let [now, best, last, week, rested] = [0, 0, -Infinity, 0, 0];
  const goesOn = (next: number) => {
    // Longer than any rest: no need to look at each day of it.
    if (next - last > 2 * 7) return false;
    for (let day = last + 1; day < next; day++) {
      if (weekOf(day) !== week) rested = 0;
      week = weekOf(day);
      if (++rested > REST_DAYS) return false;
    }
    return true;
  };
  for (const day of days) {
    if (goesOn(day)) now++;
    else [now, rested] = [1, 0];
    last = day;
    best = Math.max(best, now);
  }
  return { now: goesOn(numberOf(today)) ? now : 0, best };
}
