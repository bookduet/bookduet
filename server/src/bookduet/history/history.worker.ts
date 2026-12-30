import { answerTextWorker } from '../../modules/story-guides/text/text-worker-thread';
import type { Answer, Question } from './apart';
import { HistoryProblem } from './files/found';
import { ANY_TABLE, readAnyTable, readHistory } from './read';

void answerTextWorker<Question, Answer>(async ({ at, name, folder, columns }) => {
  try {
    if (!columns) return { inFile: await readHistory(at, name, folder) };
    return { inFile: { histories: [{ format: ANY_TABLE, buys: false, books: await readAnyTable(at, folder, columns) }] } };
  } catch (error) {
    if (!(error instanceof HistoryProblem)) throw error;
    return { why: error.why };
  }
});
