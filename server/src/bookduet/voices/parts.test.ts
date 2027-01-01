import { partsOf } from './parts';
import { secondsOf, silence, type Sound } from './sound';

const RATE = 24_000;

/** Something that is heard, for so many milliseconds. */
function speech(ms: number): Buffer {
  const samples = Buffer.alloc(((RATE * ms) / 1000) * 2);
  for (let at = 0; at < samples.length / 2; at++) samples.writeInt16LE(Math.round(6000 * Math.sin(at / 20)), at * 2);
  return samples;
}

const sound = (...ms: number[]): Sound => ({
  samples: Buffer.concat(ms.map((long, at) => (at % 2 ? silence(long, RATE) : speech(long)))),
  rate: RATE,
});

const lengths = (parts: Sound[] | null) => parts?.map((part) => Math.round(secondsOf(part) * 10) / 10);
const letters = (count: number) => 'a'.repeat(count);

describe('What was read in one go', () => {
  it('is cut where one sentence ends, and the pause stays with the sentence before it', () => {
    expect(lengths(partsOf(sound(2000, 500, 4000), [letters(30), letters(60)]))).toEqual([2.4, 4.1]);
  });

  it('loses nothing', () => {
    const whole = sound(2000, 500, 4000, 400, 1000);
    const parts = partsOf(whole, [letters(30), letters(60), letters(15)]);
    expect(Buffer.concat(parts!.map((part) => part.samples))).toEqual(whole.samples);
  });

  it('is not cut at a longer pause that is far from where the sentence can end', () => {
    expect(lengths(partsOf(sound(1000, 700, 3000, 400, 4000), [letters(40), letters(40)]))).toEqual([5, 4.1]);
  });

  it('is cut at the longer of two pauses that are near', () => {
    expect(lengths(partsOf(sound(1700, 150, 300, 600, 2000), [letters(20), letters(20)]))).toEqual([2.7, 2.1]);
  });

  it('is nothing that can be cut when it has no pauses', () => {
    expect(partsOf(sound(4000), [letters(20), letters(20)])).toBeNull();
    expect(partsOf(sound(0), [letters(20), letters(20)])).toBeNull();
    expect(partsOf(sound(500, 300, 8000), [letters(20), letters(20)])).toBeNull();
  });

  it('stays whole when it is one sentence', () => {
    const whole = sound(1000, 300, 1000);
    expect(partsOf(whole, ['One, two'])).toEqual([whole]);
  });
});
