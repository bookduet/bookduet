/** What the engine says in one breath, and how long it is silent after it, in milliseconds. */
export interface Piece {
  text: string;
  pause: number;
}

export const hasWords = (text: string): boolean => /[\p{L}\p{N}]/u.test(text);

/** The app cuts a very long sentence at a comma, and sends the parts one by one. */
export const isCutShort = (text: string): boolean => /,\s*$/.test(text);
