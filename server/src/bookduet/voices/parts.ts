import type { Sound } from './sound';

const BYTES = 2;
const FRAMES_A_SECOND = 100;
/** Of how loud it speaks: what is softer is a pause. */
const SOFT = 0.06;
/** A shorter one may be in a word. */
const SHORTEST = 0.12;
/** So much of the pause stays before the next sentence, whose first sound may be soft. */
const BEFORE_NEXT = 0.1;
/** So far from where a sentence should end it may end, in seconds, and that part of what was said since the last one. */
const NEAR = 0.5;
const NEAR_OF_LENGTH = 0.12;
/** More than three times as far is a mistake, not a pause. */
const WORST = 9;

interface Pause {
  from: number;
  to: number;
  /** How much was said before it, in frames. */
  said: number;
}

/**
 * Cuts [whole], in which [sentences] were read in one go, into one sound for each. It knows how long each should take
 * from its letters, and looks for the pauses that fit best. Null when they can't be told apart.
 */
export function partsOf(whole: Sound, sentences: string[]): Sound[] | null {
  if (sentences.length < 2) return [whole];
  const { pauses, said } = pausesIn(whole);
  const sizes = sentences.map(sizeOf);
  const all = sizes.reduce((sum, size) => sum + size, 0);
  const expected = sizes.map((size) => (size / all) * said);

  // The best way to have ended so many sentences at this pause: after one of the pauses before it.
  let best = pauses.map((pause) => ({ cost: costOf(pause.said, expected[0], pause), way: [pause] }));
  for (let ended = 1; ended < sentences.length - 1; ended++)
    best = pauses.map((pause, at) => {
      let found = { cost: Infinity, way: [] as Pause[] };
      for (const before of best.slice(0, at)) {
        const last = before.way.at(-1);
        if (!last) continue;
        const cost = before.cost + costOf(pause.said - last.said, expected[ended], pause);
        if (cost < found.cost) found = { cost, way: [...before.way, pause] };
      }
      return found;
    });
  let found = { cost: Infinity, way: [] as Pause[] };
  for (const { cost, way } of best) {
    const last = way.at(-1);
    const total = last ? cost + offBy(said - last.said, expected[expected.length - 1]) : Infinity;
    if (total < found.cost) found = { cost: total, way };
  }
  if (found.cost === Infinity) return null;

  const { samples, rate } = whole;
  const ends = found.way.map(({ to }) => Math.round((to / FRAMES_A_SECOND - BEFORE_NEXT) * rate) * BYTES);
  return [0, ...ends].map((start, at) => ({ samples: samples.subarray(start, ends[at] ?? samples.length), rate }));
}

/** Nobody pauses as long in a sentence as after it. */
const costOf = (said: number, expected: number, { from, to }: Pause): number =>
  offBy(said, expected) - 4 * Math.min((to - from) / FRAMES_A_SECOND, 0.6);

function offBy(said: number, expected: number): number {
  const off = ((said - expected) / (NEAR * FRAMES_A_SECOND + NEAR_OF_LENGTH * expected)) ** 2;
  return off > WORST ? Infinity : off;
}

const sizeOf = (sentence: string): number => (sentence.match(/[\p{L}\p{N}]/gu) ?? []).length + 1;

function pausesIn({ samples, rate }: Sound): { pauses: Pause[]; said: number } {
  const size = Math.round(rate / FRAMES_A_SECOND);
  const levels = Array.from({ length: Math.floor(samples.length / BYTES / size) }, (_, frame) => {
    let sum = 0;
    for (let at = frame * size; at < (frame + 1) * size; at++) sum += samples.readInt16LE(at * BYTES) ** 2;
    return Math.sqrt(sum / size);
  });
  const loud = levels.toSorted((one, other) => one - other)[Math.floor(levels.length * 0.9)] ?? 0;
  const pauses: Pause[] = [];
  let [said, from] = [0, -1];
  for (const [frame, level] of levels.entries()) {
    if (level <= loud * SOFT) {
      if (from < 0) from = frame;
      continue;
    }
    // What is before the first word is no pause.
    if (from >= 0 && said > 0 && frame - from >= SHORTEST * FRAMES_A_SECOND) pauses.push({ from, to: frame, said });
    from = -1;
    said++;
  }
  return { pauses, said };
}
