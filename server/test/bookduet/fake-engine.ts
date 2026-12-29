import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';

import { tone, wavOf } from './wav';

export interface Asked {
  model: string;
  voice: string;
  input: string;
  speed?: number;
  seed: number;
}

/** audio.cpp as the server sees it: it says every text in half a second. */
export async function fakeEngine() {
  const asked: Asked[] = [];
  const how = { isBroken: false };
  const server = createServer((request, response) => {
    if (request.url === '/health') return void response.end('{"status":"ok"}');
    const parts: Buffer[] = [];
    request.on('data', (part: Buffer) => parts.push(part));
    request.on('end', () => {
      asked.push(JSON.parse(Buffer.concat(parts).toString()) as Asked);
      if (how.isBroken) response.writeHead(500).end('{"error":{"message":"unknown voice"}}');
      else response.end(wavOf(tone(500)));
    });
  });
  await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
  const close = () =>
    new Promise<void>((done) => {
      server.close(() => done());
      server.closeAllConnections();
    });
  return { asked, how, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close };
}
