import { RATE } from '../../src/bookduet/voices/sound';

/** Something to hear, [ms] long. */
export function tone(ms: number): Buffer {
  const samples = Buffer.alloc(2 * Math.round((RATE * ms) / 1000));
  for (let at = 0; at < samples.length / 2; at++) samples.writeInt16LE(at % 2 ? 8000 : -8000, at * 2);
  return samples;
}

/** As the engine sends it. */
export function wavOf(samples: Buffer, rate = RATE): Buffer {
  const head = Buffer.alloc(44);
  head.write('RIFF', 0, 'latin1');
  head.writeUInt32LE(36 + samples.length, 4);
  head.write('WAVEfmt ', 8, 'latin1');
  head.writeUInt32LE(16, 16);
  head.writeUInt16LE(1, 20);
  head.writeUInt16LE(1, 22);
  head.writeUInt32LE(rate, 24);
  head.writeUInt32LE(rate * 2, 28);
  head.writeUInt16LE(2, 32);
  head.writeUInt16LE(16, 34);
  head.write('data', 36, 'latin1');
  head.writeUInt32LE(samples.length, 40);
  return Buffer.concat([head, samples]);
}
