import type { Change } from '../stresses/words';

/** A word, or a few in a row, that this reader wants to hear said otherwise. */
export interface Correction {
  /** As the book writes it. */
  word: string;
  /** As it sounds. In Russian an acute accent after a vowel is the stress. */
  said: string;
}

const ACUTE = '\u0301';
const LETTER = String.raw`[\p{L}\p{N}_\p{M}]`;

/** Changes the text of a sentence into what is to be said. What the reader corrected goes before the [stresses] that are known. */
export type Correct = (text: string, stresses?: Change[]) => string;

/** Books write one apostrophe or the other. */
const APOSTROPHE = /['’ʼ]/g;
/** Where a word ends: "don't" isn't "don", but "Don's" is Don's. */
const END = String.raw`(?!${LETTER}|['’ʼ](?!s(?!${LETTER}))${LETTER})`;

/** Longer than any sentence gets by corrections that make sense. */
const longest = (written: string): number => 1000 + 2 * written.length;

const plain = (text: string): string => text.normalize('NFC').replace(/\s+/g, ' ').trim();
/** [word] however it is written: this is what a correction goes by. */
export const wordOf = (word: string): string => plain(word).toLowerCase().replace(APOSTROPHE, "'");

export const isSameWord = (one: string, other: string): boolean => wordOf(one) === wordOf(other);

function anyOf(words: string[], flags: string): RegExp {
  const any = words
    .map((word) =>
      word
        .replace(/[.*+?^${}()|[\]\\]/g, String.raw`\$&`)
        .replaceAll(' ', String.raw`\s+`)
        .replaceAll("'", APOSTROPHE.source),
    )
    .join('|');
  return new RegExp(`(?<!${LETTER})(?:${any})${END}`, flags);
}

/** Where a sentence starts is seen by its capital. */
const startingLike = (word: string, said: string): string =>
  /^\p{Lu}/u.test(word)
    ? said.replace(/^\p{Ll}/u, (letter) => letter.toUpperCase())
    : said.replace(/^\p{Lu}(?=\p{M}?\p{Ll})/u, (letter) => letter.toLowerCase());

/** Whether a text has [word] in it. */
export function having(word: string): (text: string) => boolean {
  const pattern = anyOf([wordOf(word)], 'iu');
  return (text) => pattern.test(text.normalize('NFC'));
}

/** Puts what is said in the place of each word. Of two for the same word the first one counts. */
export function correcting(corrections: Correction[]): Correct {
  const said = new Map<string, string>();
  for (const { word, said: as } of corrections) if (!said.has(wordOf(word))) said.set(wordOf(word), as);
  // All at once, so that none changes what another has put there, and the longest first.
  const words = [...said.keys()].sort((one, other) => other.length - one.length);
  const pattern = words.length ? anyOf(words, 'giu') : null;
  return (text, stresses = []) => {
    const written = text.normalize('NFC');
    const corrected = [...(pattern ? written.matchAll(pattern) : [])].map(({ 0: word, index: at }) => {
      return { at, word, said: startingLike(word, said.get(wordOf(word)) ?? word) };
    });
    const isCorrected = ({ at }: Change) => corrected.some((one) => at >= one.at && at < one.at + one.word.length);
    const spoken = changed(written, [...corrected, ...stresses.filter((one) => !isCorrected(one))]);
    if (spoken.length > longest(written)) return text;
    // Untouched to the last bit, or it would be another sentence to whoever keeps its sound.
    return spoken === written ? text : spoken;
  };
}

function changed(text: string, changes: Change[]): string {
  let end = 0;
  const parts = changes
    .toSorted((one, other) => one.at - other.at)
    .map(({ at, word, said }) => {
      const before = text.slice(end, at);
      end = at + word.length;
      return before + said;
    });
  return parts.join('') + text.slice(end);
}

/** The ways to read [word] that one can choose from, besides writing it down: each stress there can be, and "ё" where "е" is written. */
export function readingsOf(word: string, language: string): string[] {
  const letters = [...plain(word).replaceAll(ACUTE, '')];
  if (language !== 'ru' || !letters.every((letter) => /[а-яё-]/i.test(letter))) return [];
  const vowels = [...letters.keys()].filter((at) => /[аеёиоуыэюя]/i.test(letters[at]));
  const without = letters.map((letter) => (letter === 'ё' ? 'е' : letter === 'Ё' ? 'Е' : letter));
  const as = (at: number, letter: string) => without.with(at, letter).join('');
  const stresses = vowels.length > 1 ? vowels.map((at) => as(at, without[at] + ACUTE)) : [];
  return [...stresses, ...vowels.filter((at) => /е/i.test(without[at])).map((at) => as(at, without[at] === 'е' ? 'ё' : 'Ё'))];
}
