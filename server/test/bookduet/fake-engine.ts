import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';

import { secondsOf, soundIn } from '../../src/bookduet/voices/sound';
import { tone, wavOf } from './wav';

export interface Asked {
  model: string;
  voice: string;
  input: string;
  speed?: number;
  seed: number;
  reference_text?: string;
  voice_ref?: { data: string };
}

interface Turn {
  model: string;
  request: { audio_base64: string };
}

/** audio.cpp as the server sees it: it says every text in half a second. */
export async function fakeEngine(models = ['kokoro', 'gigaedge', 'miocodec']) {
  const asked: Asked[] = [];
  /** What was given to another speaker. It comes back as long as it was. */
  const turned: { model: string; seconds: number }[] = [];
  const how: {
    models: string[];
    isBroken: boolean;
    isMute: boolean;
    crashesOn: string | null;
    waits: ((input: string) => Promise<void> | undefined) | null;
  } = {
    models,
    isBroken: false,
    isMute: false,
    crashesOn: null,
    waits: null,
  };
  const server = createServer((request, response) => {
    if (request.url === '/health') return void response.end('{"status":"ok"}');
    if (request.url === '/v1/models') return void response.end(JSON.stringify({ data: how.models.map((id) => ({ id })) }));
    const parts: Buffer[] = [];
    request.on('data', (part: Buffer) => parts.push(part));
    request.on('end', () => {
      const what = JSON.parse(Buffer.concat(parts).toString()) as Asked | Turn;
      if ('request' in what) turn(what);
      else void answer(what);
    });
    const turn = ({ model, request }: Turn) => {
      const seconds = secondsOf(soundIn(Buffer.from(request.audio_base64, 'base64')));
      turned.push({ model, seconds });
      response.end(JSON.stringify({ audio: wavOf(tone(seconds * 1000, 44_100), 44_100).toString('base64') }));
    };
    const answer = async (what: Asked) => {
      asked.push(what);
      await how.waits?.(what.input);
      if (what.input === how.crashesOn) return void response.destroy();
      if (how.isBroken) response.writeHead(500).end('{"error":{"message":"unknown voice"}}');
      else if (how.isMute) response.end();
      else response.end(what.model === 'voxcpm2' ? wavOf(tone(500, 48_000), 48_000) : wavOf(tone(500)));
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
