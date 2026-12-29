import { spawn } from 'node:child_process';

/** What both models make: one channel of 16-bit samples. */
export const RATE = 24_000;
const BYTES = 2;

/** Below it nothing is heard. */
const SILENT = 200;
/** What is kept of the silence around a piece, so that its first and last sounds stay whole. */
const EDGE_MS = 100;

const samplesIn = (ms: number): number => Math.round((RATE * ms) / 1000);

export const silence = (ms: number): Buffer => Buffer.alloc(samplesIn(ms) * BYTES);

/** The samples in a WAV file. */
export function samplesOf(wav: Buffer): Buffer {
  if (wav.toString('latin1', 0, 4) !== 'RIFF') throw new Error('The engine sent no WAV file');
  for (let at = 12; at + 8 <= wav.length;) {
    const [name, size] = [wav.toString('latin1', at, at + 4), wav.readUInt32LE(at + 4)];
    const body = wav.subarray(at + 8, at + 8 + size);
    if (name === 'fmt ' && (body.readUInt16LE(2) !== 1 || body.readUInt32LE(4) !== RATE || body.readUInt16LE(14) !== 8 * BYTES))
      throw new Error('The engine sent sound of another kind');
    if (name === 'data') return body;
    at += 8 + size + (size % 2);
  }
  throw new Error('The engine sent a WAV file without sound');
}

/** Models differ in how long they are silent around what they say. Ours are the only pauses. */
export function trimmed(samples: Buffer): Buffer {
  const count = Math.floor(samples.length / BYTES);
  const isHeard = (at: number): boolean => Math.abs(samples.readInt16LE(at * BYTES)) > SILENT;
  let [first, last] = [0, count - 1];
  while (first < count && !isHeard(first)) first++;
  while (last > first && !isHeard(last)) last--;
  if (first === count) return Buffer.alloc(0);
  const edge = samplesIn(EDGE_MS);
  return samples.subarray(Math.max(0, first - edge) * BYTES, Math.min(count, last + 1 + edge) * BYTES);
}

/** [samples] as Ogg Opus, a tenth of the size of what comes from the engine. */
export function packed(samples: Buffer, ffmpeg: string): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    const input = ['-f', 's16le', '-ar', String(RATE), '-ac', '1', '-i', 'pipe:0'];
    const output = ['-c:a', 'libopus', '-b:a', '32k', '-application', 'voip', '-f', 'ogg', 'pipe:1'];
    const run = spawn(ffmpeg, ['-hide_banner', '-loglevel', 'error', ...input, ...output], { stdio: ['pipe', 'pipe', 'pipe'] });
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
    run.stdin.end(samples);
  });
}
