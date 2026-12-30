import { dayOf, numberOf } from '../../files/cells';
import { HistoryProblem, type FoundSitting } from '../../files/found';
import { grouped } from '../../files/grouped';

const MINUTE = 60_000;
const LONGEST_PAGE = 15 * MINUTE;
const SHORT_BREAK = 10 * MINUTE;
const HALF_A_DAY = 12 * 60 * MINUTE;
const LONGEST = 2 * HALF_A_DAY;
/** Thirteen years of reading have 60,000. */
const MOST = 1_000_000;
/** Kindle is from 2007. */
const POSSIBLE = [Date.UTC(2007, 0, 1), Date.UTC(2100, 0, 1)];

interface Stretch {
  asin: string;
  from: number;
  to: number;
  millis: number;
  heard: boolean;
}

/** A table with only days counts for its days all the same: noon stands for one. */
function momentOf(text: string): number | null {
  const isMoment = /^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?(Z|[+-]\d\d:\d\d)$/.test(text);
  const day = isMoment ? null : dayOf(text);
  const moment = isMoment ? Date.parse(text) : day ? Date.parse(`${day}T12:00:00Z`) : NaN;
  return moment >= POSSIBLE[0] && moment <= POSSIBLE[1] ? moment : null;
}

const within = (least: number, value: number, most: number) => Math.min(Math.max(value, least), most);

function keep(stretches: Stretch[], stretch: Stretch): void {
  if (stretches.length >= MOST) throw new HistoryProblem('too-large');
  stretches.push(stretch);
}

function distinct(stretches: readonly Stretch[]): Stretch[] {
  return [...new Map(stretches.map((each) => [Object.values(each).join('|'), each])).values()];
}

/**
 * When something was read or heard. Two tables have the same reading: that of the devices goes further back, and the
 * one behind Kindle's own statistics has some that no device wrote down. A third has what was narrated.
 */
export class KindleTime {
  private readonly onDevices: Stretch[] = [];
  private readonly insights: Stretch[] = [];
  /** Those without a length say which book the next ones are from. */
  private readonly voices: Stretch[] = [];

  get isEmpty(): boolean {
    return this.onDevices.length === 0 && this.insights.length === 0;
  }

  /** A book left open on a computer is no reading: a page that wasn't turned counts for so long at most. */
  onDevice(asin: string, from: string, to: string, millis: string, pages: string): void {
    const turned = numberOf(pages);
    this.add(this.onDevices, asin, from, to, millis, turned === null ? Infinity : within(1, Math.trunc(turned) + 1, MOST) * LONGEST_PAGE);
  }

  inInsights(asin: string, from: string, to: string, millis: string): void {
    this.add(this.insights, asin, from, to, millis, Infinity);
  }

  private add(into: Stretch[], asin: string, from: string, to: string, millis: string, most: number): void {
    const long = Math.trunc(numberOf(millis) ?? 0);
    if (long < 1 || long > LONGEST) return;
    const end = momentOf(to);
    const start = momentOf(from) ?? (end === null ? null : end - long);
    if (start === null || !asin) return;
    const until = within(start + long, end ?? 0, start + LONGEST);
    // Where in it the pages were turned isn't known. The rest is free for what was read elsewhere meanwhile.
    keep(into, { asin, from: start, to: long > most ? start + most : until, millis: Math.min(long, most), heard: false });
  }

  /** Written down when the voice stopped. Most rows don't name the book: it is the one of the row before. */
  narrated(asin: string, at: string, seconds: string): void {
    const end = momentOf(at);
    if (end === null) return;
    const long = within(0, Math.trunc((numberOf(seconds) ?? 0) * 1000), HALF_A_DAY);
    if (asin || long > 0) keep(this.voices, { asin, from: end - long, to: end, millis: long, heard: true });
  }

  /** By the ASIN of the book, in the order they were. */
  sittings(): Map<string, FoundSitting[]> {
    // A table can be in the file twice.
    const onDevices = distinct(this.onDevices);
    const devices = new Taken(onDevices);
    const read = [...onDevices, ...distinct(this.insights).filter(({ from, to }) => devices.within(from, to) === 0)];
    const eyes = new Taken(read);
    const heard = named(distinct(this.voices).sort((a, b) => a.to - b.to)).flatMap((stretch) => {
      // Who reads along with the voice reads.
      const alone = stretch.millis - eyes.within(stretch.from, stretch.to);
      return alone >= MINUTE ? [{ ...stretch, millis: alone }] : [];
    });
    const byBook = grouped([...read, ...heard], ({ asin }) => asin);
    return new Map(
      [...byBook].map(([asin, all]) => {
        const kinds = [false, true].map((heard) => all.filter((each) => each.heard === heard).sort((a, b) => a.from - b.from));
        return [asin, kinds.flatMap(joined).sort((a, b) => a.startedAt - b.startedAt)];
      }),
    );
  }
}

function named(narrated: readonly Stretch[]): Stretch[] {
  let last: Stretch | undefined;
  return narrated.flatMap((stretch) => {
    if (stretch.asin) last = stretch;
    return last && stretch.from - last.to < HALF_A_DAY && stretch.millis > 0 ? [{ ...stretch, asin: last.asin }] : [];
  });
}

/** A device writes a new row whenever it wakes up. */
function joined(stretches: readonly Stretch[]): FoundSitting[] {
  const all: FoundSitting[] = [];
  for (const next of stretches) {
    const last = all.at(-1);
    const end = Math.max(last?.endedAt ?? 0, next.to);
    if (last && next.from - last.endedAt < SHORT_BREAK && end - last.startedAt <= LONGEST) {
      last.endedAt = end;
      last.millis = Math.min(last.millis + next.millis, end - last.startedAt);
    } else {
      all.push({ startedAt: next.from, endedAt: next.to, millis: next.millis, heard: next.heard });
    }
  }
  return all;
}

/** The moments that are in some stretches, and how many of them are in others. */
class Taken {
  private readonly parts: { from: number; to: number }[] = [];

  constructor(stretches: readonly Stretch[]) {
    for (const { from, to } of [...stretches].sort((a, b) => a.from - b.from)) {
      const last = this.parts.at(-1);
      if (last && from <= last.to) last.to = Math.max(last.to, to);
      else this.parts.push({ from, to });
    }
  }

  within(start: number, end: number): number {
    let [low, high] = [0, this.parts.length];
    while (low < high) {
      const middle = (low + high) >> 1;
      if (this.parts[middle].to < start) low = middle + 1;
      else high = middle;
    }
    let sum = 0;
    for (let at = low; at < this.parts.length && this.parts[at].from < end; at++) {
      sum += Math.min(this.parts[at].to, end) - Math.max(this.parts[at].from, start);
    }
    return sum;
  }
}
