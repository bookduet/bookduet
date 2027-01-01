import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';

import { ONLY_ASKING } from '../../src/bookduet/voices/engine';
import { soundIn } from '../../src/bookduet/voices/sound';
import { ramp, tone, wavOf } from './wav';

export interface Asked {
  model: string;
  voice: string;
  input: string;
  speed?: number;
  seed: number;
  reference_text?: string;
  voice_ref?: { data: string };
  ahead?: boolean;
}

interface Turn {
  model: string;
  request: { audio_base64: string };
}

/** Half a second for each sentence, and as long a pause between two. */
const oneByOne = (text: string): Buffer =>
  Buffer.concat(text.split(/(?<=[.!?]) /).flatMap((_, at) => [...(at ? [Buffer.alloc(48_000)] : []), tone(500, 48_000)]));

/** audio.cpp as the server sees it: it says every text in half a second. */
export async function fakeEngine(models = ['kokoro', 'gigaedge', 'miocodec']) {
  /** What somebody wants to hear. */
  const asked: Asked[] = [];
  /** What was given to another speaker. It comes back as it was. */
  const turned: string[] = [];
  const how: {
    models: string[];
    /** So many texts at once, if it says so. */ together: number | null;
    /** With it, nothing else goes wrong. */ only: string | null;
    isBroken: boolean;
    isBusy: boolean;
    cannotTurn: boolean;
    isMute: boolean;
    crashesOn: string | null;
    waits: ((input: string) => Promise<void> | undefined) | null;
  } = {
    models,
    together: null,
    only: null,
    isBroken: false,
    isBusy: false,
    cannotTurn: false,
    isMute: false,
    crashesOn: null,
    waits: null,
  };
  const server = createServer((request, response) => {
    if (request.url === '/health') return void response.end('{"status":"ok"}');
    if (request.url === '/v1/models')
      return void response.end(JSON.stringify({ data: how.models.map((id) => ({ id, ...(how.together ? { together: how.together } : {}) })) }));
    const parts: Buffer[] = [];
    request.on('data', (part: Buffer) => parts.push(part));
    request.on('end', () => {
      const what = JSON.parse(Buffer.concat(parts).toString()) as Asked | Turn;
      if ('request' in what) turn(what);
      else void answer(what);
    });
    const turn = ({ model, request }: Turn) => {
      turned.push(model);
      const { samples, rate } = soundIn(Buffer.from(request.audio_base64, 'base64'));
      if (how.cannotTurn) response.writeHead(500).end('{"error":{"message":"no such model"}}');
      else response.end(JSON.stringify({ audio: wavOf(samples, rate).toString('base64') }));
    };
    const answer = async (what: Asked) => {
      if (what.seed !== ONLY_ASKING) asked.push(what);
      await how.waits?.(what.input);
      if (what.input === how.crashesOn) return void response.destroy();
      if (how.only && what.input !== how.only) return void response.end(wavOf(tone(500)));
      if (how.isBusy) response.writeHead(503).end('{"error":{"message":"server_busy"}}');
      else if (how.isBroken) response.writeHead(500).end('{"error":{"message":"unknown voice"}}');
      else if (how.isMute) response.end();
      else response.end(what.model === 'voxcpm2' ? wavOf(oneByOne(what.input), 48_000) : wavOf(what.input.length > 30 ? tone(1500) : ramp()));
    };
  });
  await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
  const close = () =>
    new Promise<void>((done) => {
      server.close(() => done());
      server.closeAllConnections();
    });
  return { asked, turned, how, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close };
}
