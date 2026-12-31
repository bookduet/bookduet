import { wavOf as wav } from '../../src/bookduet/voices/sound';

const RATE = 24_000;

/** Something to hear, [ms] long. */
export function tone(ms: number, rate = RATE): Buffer {
  const samples = Buffer.alloc(2 * Math.round((rate * ms) / 1000));
  for (let at = 0; at < samples.length / 2; at++) samples.writeInt16LE(at % 2 ? 8000 : -8000, at * 2);
  return samples;
}

/** As the engine sends it. */
export const wavOf = (samples: Buffer, rate = RATE): Buffer => wav({ samples, rate });
