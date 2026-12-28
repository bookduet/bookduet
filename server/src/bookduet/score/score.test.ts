import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { scaleOf } from './scales';
import { authorScore, narrationScore, onOurScale, scoreOf, stepsOf, worthOf, type Mark } from './score';

/** A phone without a server does the same sum for the sites it may ask, and its tests read the same file. */
const shared = JSON.parse(readFileSync(join(__dirname, '../../../../docs/bookduet/rules/score.json'), 'utf8')) as {
  scales: Record<string, { outOf: number }>;
  cases: { what: string; marks: Omit<Mark, 'outOf'>[]; score: number | null; ratings: number }[];
  worth: { what: string; score: number; ratings: number; worth: number }[];
};

const goodreads = (value: number, ratings: number): Mark => ({ source: 'goodreads', value, outOf: 5, ratings });
const fantlab = (value: number, ratings: number): Mark => ({ source: 'fantlab', value, outOf: 10, ratings });
const score = (...marks: Mark[]) => scoreOf(marks)!;

describe('score', () => {
  // The table of the approved design.
  it.each([
    [4.8, 10_000, 4.75, 4.58],
    [4.8, 100, 4.68, 4.47],
    [4.8, 10, 4.35, 4.05],
    [4.3, 10_000, 4.28, 4.11],
    [4.3, 10, 4.13, 3.83],
  ])('Goodreads %s from %s ratings shows %s and ranks as %s', (value, ratings, shown, ranked) => {
    const { score: number, safe } = score(goodreads(value, ratings));
    expect(number).toBeCloseTo(shown, 1);
    expect(Math.abs(number - shown)).toBeLessThan(0.011);
    expect(Math.abs(4 + 0.3 * safe - ranked)).toBeLessThan(0.011);
  });

  it('adds up Hyperion by hand', () => {
    // Goodreads:    (4.21 - 4) / .25 = .84,         weight .0625 / (.9025 / 130489 + .0169) = 3.697
    // Open Library: (4.19 - 4) / .3 = .633,         weight .8 * .09 / (1.21 / 159 + .01) = 4.089
    // FantLab:      (8.64 - 7.87) / .56 = 1.375,    weight .3136 / (2.89 / 10605 + .0625) = 4.996
    // (3.105 + 2.590 + 6.870) / (1 + 12.782) = .912, so 4 + .3 * .912 = 4.27; ranked .912 - 1.28 / sqrt(13.782) = .567
    const hyperion = score(goodreads(4.21, 130_489), { source: 'openlibrary', value: 4.19, outOf: 5, ratings: 159 }, fantlab(8.64, 10_605));
    expect(hyperion.above).toBeCloseTo(0.912, 2);
    expect(hyperion.safe).toBeCloseTo(0.567, 2);
    expect(hyperion.score).toBe(4.27);
    expect(hyperion.ratings).toBe(130_489 + 159 + 10_605);
  });

  it('puts a good book many rated above a perfect one three people rated', () => {
    const perfect = score({ source: 'openlibrary', value: 5, outOf: 5, ratings: 3 });
    expect(perfect.score).toBeLessThan(4.2);
    expect(perfect.safe).toBeLessThan(score(fantlab(8.5, 3568)).safe);
  });

  it.each(shared.cases)('says the same as the phone: $what', ({ marks, score: said, ratings }) => {
    const found = scoreOf(marks.map((mark) => ({ ...mark, outOf: shared.scales[mark.source].outOf })));
    expect({ score: found?.score ?? null, ratings: found?.ratings ?? 0 }).toEqual({ score: said, ratings });
  });

  it.each(Object.entries(shared.scales))('measures %s as the phone does', (source, { outOf, ...scale }) => {
    expect(scaleOf(source, outOf)).toEqual(scale);
  });

  it('gives the usual book of every site the usual score', () => {
    for (const mark of [goodreads(4, 9000), fantlab(7.87, 9000), { source: 'amazon', value: 4.45, outOf: 5, ratings: 9000 }]) {
      expect(score(mark).score).toBe(4);
      expect(onOurScale(mark)).toBe(4);
    }
  });

  it('halves nothing: FantLab 8.7 of 10 and LiveLib 4.5 of 5 are both good', () => {
    expect(onOurScale(fantlab(8.7, 3000))).toBe(4.44);
    expect(onOurScale({ source: 'livelib', value: 4.5, outOf: 5, ratings: 30_000 })).toBe(4.4);
  });

  it('stays within 1 and 5, and knows no score without ratings', () => {
    expect(score(goodreads(5, 1_000_000)).score).toBeLessThanOrEqual(5);
    expect(score(goodreads(1, 1_000_000)).score).toBeGreaterThanOrEqual(1);
    expect(scoreOf([])).toBeNull();
    expect(scoreOf([goodreads(0, 0)])).toBeNull();
  });

  it('believes a site nobody measured half as much', () => {
    const [known, unknown] = [score(goodreads(4.8, 1000)), score({ source: 'somewhere', value: 96, outOf: 100, ratings: 1000 })];
    expect(unknown.score).toBeGreaterThan(4);
    expect(unknown.score).toBeLessThan(known.score);
  });

  it.each(shared.worth)('gives a book the same place as the phone: $what', ({ worth, ...rated }) => {
    expect(worthOf(rated)).toBeCloseTo(worth, 4);
  });

  it('puts a high score from many before one from few, and before a lower one from as many', () => {
    const inOrder = [...shared.worth].sort((a, b) => worthOf(b) - worthOf(a));
    expect(inOrder).toEqual(shared.worth);
  });

  it('compares how many read a book within its own site', () => {
    expect(stepsOf({ readers: 60_000, usual: Math.log(1000), apart: 2 })).toBeCloseTo(2.05, 2);
    expect(stepsOf({ readers: 210, usual: Math.log(3.5), apart: 2 })).toBeCloseTo(2.05, 2);
    expect(stepsOf({ readers: 210, usual: 1, apart: 0 })).toBe(0);
  });

  it('scores a narration by itself', () => {
    expect(narrationScore({ value: 4.93, outOf: 5, ratings: 296_881 })).toBe(4.9);
    expect(narrationScore({ value: 3.1, outOf: 5, ratings: 90 })).toBe(3.29);
    expect(narrationScore({ value: 5, outOf: 5, ratings: 1 })).toBe(4.56);
    expect(narrationScore({ value: 5, outOf: 5, ratings: 0 })).toBeNull();
  });

  it('wants more than one hit of the best author', () => {
    // One book two steps above: 4 + .3 * 2 / 4. Ten books one and a half above: 4 + .3 * 15 / 13.
    expect(authorScore([2])).toBe(4.15);
    expect(authorScore(Array(10).fill(1.5))).toBe(4.35);
    expect(authorScore([])).toBe(4);
  });
});
