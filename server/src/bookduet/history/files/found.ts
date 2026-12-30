/** A day as "2025-05-03". */
export type Day = string;

/** One book as a history has it, before anyone knows which it is. The app has the same in HistoryFormat.kt. */
export interface FoundPast {
  title: string;
  author: string;
  isbn: string | null;
  series: string | null;
  startedOn: Day | null;
  finishedOn: Day | null;
  /** Also when nobody wrote down the day. */
  finished: boolean;
  opened: boolean;
  /** Out of 5. */
  stars: number | null;
  minutes: number | null;
  /** Shelves, tags and other words for it, in any language: they tell a children's book. */
  kinds: string[];
  /** What it is for sure, the most telling first. */
  genres: string[];
  notes: FoundNote[];
  /** When it was read and heard, for the statistics. No moment is in two of them. */
  sittings: FoundSitting[];
}

/** A stretch of reading or listening. Moments are in milliseconds since 1970, and `millis` is without the pauses. */
export interface FoundSitting {
  startedAt: number;
  endedAt: number;
  millis: number;
  heard: boolean;
}

export interface FoundNote {
  text: string | null;
  note: string | null;
  on: Day | null;
}

type Told = Partial<FoundPast> & { title: string; author: string };

/** A book of which only this was told. */
export function found(told: Told): FoundPast {
  const finished = told.finished ?? !!told.finishedOn;
  return {
    ...{ isbn: null, series: null, startedOn: null, finishedOn: null, stars: null, minutes: null, kinds: [], genres: [], notes: [], sittings: [] },
    opened: finished,
    ...told,
    finished,
  };
}

export type HistoryFault = 'not-a-history' | 'empty' | 'damaged' | 'too-large';

/** Why a history can't be read, in the ways the reader can do something about. */
export class HistoryProblem extends Error {
  constructor(
    readonly why: HistoryFault,
    cause?: unknown,
  ) {
    super(why, { cause });
    this.name = 'HistoryProblem';
  }
}
