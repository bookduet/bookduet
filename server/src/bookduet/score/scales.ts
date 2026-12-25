/** How the ratings of one site are spread, in the site's own numbers. */
export interface Scale {
  /** What a usual book gets. */
  usual: number;
  /** How far books lie apart. */
  apart: number;
  /** How far the readers of one book lie apart. */
  voters: number;
  /** What sites go on to disagree about, however many people rate. */
  floor: number;
  /** From 0 to 1. */
  trust: number;
}

// Goodreads, Amazon and Open Library were measured, FantLab partly (see "Book discovery and ratings design").
// The others are guesses, so they are trusted less until enough of their books are here to measure them.
const SCALES: Record<string, Scale> = {
  goodreads: { usual: 4.0, apart: 0.25, voters: 0.95, floor: 0.13, trust: 1 },
  amazon: { usual: 4.45, apart: 0.26, voters: 0.98, floor: 0.13, trust: 0.7 },
  openlibrary: { usual: 4.0, apart: 0.3, voters: 1.1, floor: 0.1, trust: 0.8 },
  fantlab: { usual: 7.87, apart: 0.56, voters: 1.7, floor: 0.25, trust: 1 },
  livelib: { usual: 4.1, apart: 0.3, voters: 0.95, floor: 0.15, trust: 0.8 },
  hardcover: { usual: 3.95, apart: 0.27, voters: 0.95, floor: 0.15, trust: 0.7 },
  audible: { usual: 4.5, apart: 0.22, voters: 0.9, floor: 0.13, trust: 0.5 },
};

/** A site nobody measured is taken to be like the others, and trusted half. */
export function scaleOf(source: string, outOf: number): Scale {
  const share = outOf / 5;
  return SCALES[source] ?? { usual: 4.1 * share, apart: 0.3 * share, voters: share, floor: 0.15 * share, trust: 0.5 };
}

/** Narration is rated high everywhere it is rated at all, so it has its own usual. */
export const NARRATION: Scale = { usual: 4.5, apart: 0.35, voters: 0.9, floor: 0.1, trust: 1 };

export const measured = Object.keys(SCALES);
