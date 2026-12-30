import { ServiceUnavailableException } from '@nestjs/common';

import { startTextWorker, textWorkerAnswer } from '../../modules/story-guides/text/text-worker';
import type { BookText } from './chapters';
import { NoWords } from './no-words';

export interface Question {
  path: string;
  language: string | null;
}
export type Answer = { text: BookText } | { why: NoWords['why']; because?: { name: string; message: string } };

/** Most books take a few seconds, a collection of a hundred novels a minute when the server has much else to do. */
const MOST_MS = 180_000;
/** Who comes after so many is asked to try again, not left waiting for minutes. */
const MOST_WAITING = 5;

let turn: Promise<unknown> = Promise.resolve();
let waiting = 0;

/**
 * Reads a book in a thread of its own, one book at a time: whatever is in the file, the server goes on answering, and
 * neither its time nor its memory runs out. Throws [NoWords].
 */
export function readApart(path: string, language: string | null, mostMs = MOST_MS): Promise<BookText> {
  if (waiting >= MOST_WAITING) return Promise.reject(new ServiceUnavailableException('Other books are being read'));
  waiting++;
  const read = turn.then(async () => {
    const startedAt = Date.now();
    const question: Question = { path, language };
    const worker = startTextWorker(__dirname, 'book.worker', question);
    let answer: Answer;
    try {
      answer = await textWorkerAnswer<Answer>(worker, mostMs);
    } catch (error) {
      throw new NoWords('damaged', { cause: error, durationMs: Date.now() - startedAt });
    } finally {
      waiting--;
      void worker.terminate();
    }
    if ('text' in answer) return answer.text;
    const cause = answer.because && Object.assign(new Error(), answer.because);
    throw new NoWords(answer.why, { cause, durationMs: Date.now() - startedAt });
  });
  turn = read.catch(() => undefined);
  return read;
}
