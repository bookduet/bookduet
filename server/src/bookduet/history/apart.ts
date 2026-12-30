import type { HistoryColumns } from '@bookorbit/types';
import { startTextWorker, textWorkerAnswer } from '../../modules/story-guides/text/text-worker';
import { HistoryProblem, type HistoryFault } from './files/found';
import type { InFile } from './read';

export interface Question {
  at: string;
  name: string;
  folder: string;
  /** What the reader said is in the table. Without it the server looks what the file is. */
  columns?: HistoryColumns;
}
export type Answer = { inFile: InFile } | { why: HistoryFault };

/** Amazon's file of thirteen years takes a second. */
const MOST_MS = 5 * 60_000;

/** Reads a file in a thread of its own: whatever is in it, the server goes on answering. Throws a [HistoryProblem]. */
export async function readApart(question: Question, mostMs = MOST_MS): Promise<InFile> {
  const worker = startTextWorker(__dirname, 'history.worker', question);
  let answer: Answer;
  try {
    answer = await textWorkerAnswer<Answer>(worker, mostMs);
  } catch (error) {
    throw new HistoryProblem('damaged', error);
  } finally {
    void worker.terminate();
  }
  if ('why' in answer) throw new HistoryProblem(answer.why);
  return answer.inFile;
}
