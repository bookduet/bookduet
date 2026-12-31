import { spawn } from 'node:child_process';

/** One channel of 16-bit samples, so many a second. */
export interface Sound {
  samples: Buffer;
  rate: number;
}

const BYTES = 2;

/** Below it nothing is heard. */
const SILENT = 200;
/** What is kept of the silence around a piece, so that its first and last sounds stay whole. */
const EDGE_MS = 100;

const samplesIn = (ms: number, rate: number): number => Math.round((rate * ms) / 1000);

export const silence = (ms: number, rate: number): Buffer => Buffer.alloc(samplesIn(ms, rate) * BYTES);

/** What is in a WAV file. */
export function soundIn(wav: Buffer): Sound {
  if (wav.toString('latin1', 0, 4) !== 'RIFF') throw new Error('The engine sent no WAV file');
  let rate = 0;
  for (let at = 12; at + 8 <= wav.length;) {
    const [name, size] = [wav.toString('latin1', at, at + 4), wav.readUInt32LE(at + 4)];
    const body = wav.subarray(at + 8, at + 8 + size);
    if (name === 'fmt ') {
      if (body.readUInt16LE(0) !== 1 || body.readUInt16LE(2) !== 1 || body.readUInt16LE(14) !== 8 * BYTES)
        throw new Error('The engine sent sound of another kind');
      rate = body.readUInt32LE(4);
    }
    if (name === 'data' && rate) return { samples: body, rate };
    at += 8 + size + (size % 2);
  }
  throw new Error('The engine sent a WAV file without sound');
}

export function wavOf({ samples, rate }: Sound): Buffer {
  const head = Buffer.alloc(44);
  head.write('RIFF', 0, 'latin1');
  head.writeUInt32LE(36 + samples.length, 4);
  head.write('WAVEfmt ', 8, 'latin1');
  head.writeUInt32LE(16, 16);
  head.writeUInt16LE(1, 20);
  head.writeUInt16LE(1, 22);
  head.writeUInt32LE(rate, 24);
  head.writeUInt32LE(rate * BYTES, 28);
  head.writeUInt16LE(BYTES, 32);
  head.writeUInt16LE(8 * BYTES, 34);
  head.write('data', 36, 'latin1');
  head.writeUInt32LE(samples.length, 40);
  return Buffer.concat([head, samples]);
}

/** Models differ in how long they are silent around what they say. Ours are the only pauses. */
export function trimmed({ samples, rate }: Sound): Sound {
  const count = Math.floor(samples.length / BYTES);
  const isHeard = (at: number): boolean => Math.abs(samples.readInt16LE(at * BYTES)) > SILENT;
  let [first, last] = [0, count - 1];
  while (first < count && !isHeard(first)) first++;
  while (last > first && !isHeard(last)) last--;
  if (first === count) return { samples: Buffer.alloc(0), rate };
  const edge = samplesIn(EDGE_MS, rate);
  return { samples: samples.subarray(Math.max(0, first - edge) * BYTES, Math.min(count, last + 1 + edge) * BYTES), rate };
}

/** The part of [whole] that begins after [before] seconds and is [long] seconds long. */
export function partOf({ samples, rate }: Sound, before: number, long: number): Sound {
  const start = Math.round(before * rate);
  return { samples: samples.subarray(start * BYTES, (start + Math.round(long * rate)) * BYTES), rate };
}

export const secondsOf = ({ samples, rate }: Sound): number => samples.length / BYTES / rate;

/** As Ogg Opus, a tenth of the size of what comes from the engine, and louder by [gain] decibels. */
export function packed({ samples, rate }: Sound, ffmpeg: string, gain = 0): Promise<Buffer> {
  const input = ['-f', 's16le', '-ar', String(rate), '-ac', '1', '-i', 'pipe:0'];
  const louder = gain ? ['-af', `volume=${gain}dB,alimiter=limit=0.95:level=disabled`] : [];
  // What has high sounds keeps them.
  const quality = rate > 24_000 ? ['-b:a', '48k', '-application', 'audio'] : ['-b:a', '32k', '-application', 'voip'];
  return throughFfmpeg(ffmpeg, [...input, ...louder, '-c:a', 'libopus', ...quality, '-f', 'ogg', 'pipe:1'], samples);
}

/** What ffmpeg writes when it is given [bytes]. */
export function throughFfmpeg(ffmpeg: string, args: string[], bytes: Buffer): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    const run = spawn(ffmpeg, ['-hide_banner', '-loglevel', 'error', ...args], { stdio: ['pipe', 'pipe', 'pipe'] });
    // First of all: when it can't even start, it has no pipes to listen to.
    run.on('error', reject);
    const [made, said]: [Buffer[], Buffer[]] = [[], []];
    run.stdout.on('data', (part: Buffer) => made.push(part));
    run.stderr.on('data', (part: Buffer) => said.push(part));
    // When ffmpeg stops early, its exit code says why. Without a listener the broken pipe would end the server.
    run.stdin.on('error', () => undefined);
    run.on('close', (code) => {
      if (code === 0) resolve(Buffer.concat(made));
      else reject(new Error(`ffmpeg ended with ${code}: ${Buffer.concat(said).toString().slice(0, 500)}`));
    });
    run.stdin.end(bytes);
  });
}
