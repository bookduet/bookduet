import { NARRATION, scaleOf, type Scale } from './scales';

// One score out of 5 from sites with different scales. Everything here is a pure function; `order.ts` says the same to
// the database, for lists too long to load.

/** What one site says, in its own numbers. */
export interface Mark {
  source: string;
  value: number;
  outOf: number;
  ratings: number;
}

/** How many read it on one site, and how many read a usual book of its language there. As logarithms. */
export interface Crowd {
  readers: number;
  usual: number;
  apart: number;
}

export interface Score {
  /** Out of 5. */
  score: number;
  ratings: number;
  /** How far above a usual book, in steps between books. */
  above: number;
  /** The same when it turns out less well than it looks: for the order of lists. */
  safe: number;
}

/** What a usual book gets, and how much each step above it adds. */
export const TYPICAL = 4;
export const STEP = 0.3;
/** One in ten books turns out lower than this many errors below its score. */
export const CAUTION = 1.28;
/** What one step in readers is worth beside the score. */
export const READERS = 0.075;
/** As many usual books as are added to an author's own, so that one hit isn't enough. */
export const USUAL_BOOKS = 3;

const limited = (score: number) => Math.min(5, Math.max(1, score));
const rounded = (score: number) => Math.round(score * 100) / 100;

/** How far above that site's usual book, and how much that says. */
function standing(mark: Mark, scale: Scale) {
  const doubt = scale.voters ** 2 / mark.ratings + scale.floor ** 2;
  return { above: (mark.value - scale.usual) / scale.apart, weight: (scale.trust * scale.apart ** 2) / doubt };
}

/** Null when nobody rated it. Few ratings pull it to a usual book, many bring it to what they say. */
export function scoreOf(marks: readonly Mark[]): Score | null {
  const rated = marks.filter((mark) => mark.ratings > 0);
  if (rated.length === 0) return null;
  const standings = rated.map((mark) => standing(mark, scaleOf(mark.source, mark.outOf)));
  const weight = 1 + standings.reduce((sum, each) => sum + each.weight, 0);
  const above = standings.reduce((sum, each) => sum + each.weight * each.above, 0) / weight;
  return {
    score: rounded(limited(TYPICAL + STEP * above)),
    ratings: rated.reduce((sum, mark) => sum + mark.ratings, 0),
    above,
    safe: above - CAUTION / Math.sqrt(weight),
  };
}

/** One site's own rating on our scale, as it is: for showing beside the others. */
export function onOurScale(mark: Mark): number {
  return rounded(limited(TYPICAL + STEP * standing(mark, scaleOf(mark.source, mark.outOf)).above));
}

/** Of a recording, not of the book. Null when nobody rated it. */
export function narrationScore(mark: Omit<Mark, 'source'>): number | null {
  if (mark.ratings <= 0) return null;
  const { value, usual } = { value: (mark.value / mark.outOf) * 5, usual: NARRATION.usual };
  const { weight } = standing({ ...mark, source: '', value }, NARRATION);
  return rounded(limited((weight * value + usual) / (weight + 1)));
}

/** Where a book stands among all: many happy readers come first. */
export function lovedOrder(score: Score, crowds: readonly Crowd[]): number {
  const steps = crowds.map((crowd) => stepsOf(crowd));
  const step = steps.length === 0 ? 0 : steps.reduce((sum, each) => sum + each, 0) / steps.length;
  return STEP * score.safe + READERS * step;
}

/** How many more or fewer read it than usual, on that site and in that language. */
export function stepsOf(crowd: Crowd): number {
  return crowd.apart > 0 ? (Math.log(crowd.readers) - crowd.usual) / crowd.apart : 0;
}

/** Over all books of an author. */
export function authorScore(aboves: readonly number[]): number {
  return rounded(limited(TYPICAL + (STEP * aboves.reduce((sum, each) => sum + each, 0)) / (aboves.length + USUAL_BOOKS)));
}
