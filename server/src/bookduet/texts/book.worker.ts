import { answerTextWorker } from '../../modules/story-guides/text/text-worker-thread';
import type { Answer, Question } from './apart';
import { readBook } from './file';
import { NoWords } from './no-words';

void answerTextWorker<Question, Answer>(async ({ path, language }) => {
  try {
    return { text: await readBook(path, language) };
  } catch (error) {
    if (!(error instanceof NoWords)) throw error;
    const { why, cause } = error;
    return { why, because: cause instanceof Error ? { name: cause.name, message: cause.message } : undefined };
  }
});
