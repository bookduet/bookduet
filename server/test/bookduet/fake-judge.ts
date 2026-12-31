import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';

export interface Question {
  model: string;
  priority: string;
  max_tokens: number;
  messages: { content: string }[];
}

/** A language model as the server sees it: it takes the meaning that [how.means] picks, wherever it stands. */
export async function fakeJudge() {
  const asked: { sentence: string; word: string; isLong: boolean }[] = [];
  const bodies: Question[] = [];
  const how: {
    /** Null: it isn't sure, and says the first one. */
    means: (sentence: string, word: string, meanings: string[], isLong: boolean) => number | null;
    status: number;
    isMute: boolean;
    waits: (() => Promise<void> | undefined) | null;
    atOnce: number;
  } = { means: () => 0, status: 200, isMute: false, waits: null, atOnce: 0 };
  let now = 0;
  const server = createServer((request, response) => {
    const parts: Buffer[] = [];
    request.on('data', (part: Buffer) => parts.push(part));
    request.on('end', () => void answer(JSON.parse(Buffer.concat(parts).toString()) as Question));
    const answer = async (body: Question) => {
      how.atOnce = Math.max(how.atOnce, ++now);
      bodies.push(body);
      const [, sentence, word, one, other] = /книги: «(.*)»\nЧто значит здесь слово «(.*)»\?\n1\) (.*)\n2\) (.*)\n/.exec(body.messages[0].content)!;
      const isLong = body.max_tokens > 10;
      asked.push({ sentence, word, isLong });
      await how.waits?.();
      now--;
      const sorted = [one, other].toSorted();
      const chosen = how.means(sentence, word, sorted, isLong);
      const number = chosen === null ? 1 : [one, other].indexOf(sorted[chosen]) + 1;
      const content = isLong ? `Слово связано с 1 или 2 другими.\n${number}` : `**${number}**`;
      response
        .writeHead(how.status, { 'content-type': 'application/json' })
        .end(JSON.stringify({ choices: [{ message: { content: how.isMute ? '' : content } }] }));
    };
  });
  await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
  const close = () =>
    new Promise<void>((done) => {
      server.close(() => done());
      server.closeAllConnections();
    });
  return { asked, bodies, how, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close };
}
