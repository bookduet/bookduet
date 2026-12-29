import { hasWords, isCutShort, type Piece } from './piece';

const AFTER_SENTENCE = 400;
const AFTER_CLAUSE = 150;

/** Kokoro takes text as it is. */
export function englishPieces(text: string): Piece[] {
  return hasWords(text) ? [{ text: text.trim(), pause: isCutShort(text) ? AFTER_CLAUSE : AFTER_SENTENCE }] : [];
}
