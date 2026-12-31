import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

/** Beside this file, or where the build puts what is not code. */
const FOLDERS = [__dirname, join(__dirname, '../../src/bookduet/stresses')];

/** One way to read a word that is written like another. */
export interface Reading {
  /** With an acute accent after the stressed vowel. */
  said: string;
  /** What the word means then, for the judge to choose by. */
  means: string;
  /** Of a noun: one thing in the genitive, or many. */
  number?: 'one' | 'many';
}

/** A word of a sentence with two readings. */
export interface Doubt {
  /** Where it begins. */
  at: number;
  word: string;
  readings: [Reading, Reading];
}

/** A word where it stands in a sentence, and what is said there instead. */
export interface Change {
  at: number;
  word: string;
  said: string;
}

export type Words = Map<string, [Reading, Reading]>;

/** What words.tsv has. How it is written stands at its top. */
export function wordsIn(table: string): Words {
  const lines = table.split('\n').filter((line) => line && !line.startsWith('#'));
  const shared = new Map(lines.filter((line) => line.startsWith('@')).map((line) => line.split('\t') as [string, string]));
  const reading = (said: string, means: string): Reading => {
    const [kind] = /^@[\w-]+/.exec(means) ?? [];
    if (!kind) return { said, means };
    const text = shared.get(kind);
    if (!text) throw new Error(`words.tsv does not say what ${kind} is`);
    const number = kind === '@one' ? 'one' : kind === '@many' ? 'many' : undefined;
    return { said, means: text + means.slice(kind.length), ...(number ? { number } : {}) };
  };
  return new Map(
    lines
      .filter((line) => !line.startsWith('@'))
      .map((line) => {
        const [word, one, itsMeaning, other, otherMeaning] = line.split('\t');
        return [word, [reading(one, itsMeaning), reading(other, otherMeaning)]];
      }),
  );
}

let all: Words | undefined;

export function words(): Words {
  if (!all) {
    const file = FOLDERS.map((folder) => join(folder, 'words.tsv')).find((path) => existsSync(path));
    if (!file) throw new Error('words.tsv is missing from this build');
    all = wordsIn(readFileSync(file, 'utf8'));
  }
  return all;
}

const ALONE = /(?<![\p{L}\p{N}_\p{M}-])[а-яё]+(?![\p{L}\p{N}_\p{M}-])/giu;

/** The words of [sentence] with two readings. One with a stress, or with "ё", has only one. */
export const doubtsIn = (sentence: string): Doubt[] =>
  [...sentence.matchAll(ALONE)].flatMap(({ 0: word, index: at }) => {
    const readings = words().get(word.toLowerCase());
    return readings ? [{ at, word, readings }] : [];
  });

/** After these there is always one thing, in the genitive. */
const ONE = new Set(
  (
    'ни два две три четыре оба обе полтора полторы из изо из-за из-под от ото до без безо для у около после возле вокруг ' +
    'кроме против среди мимо вдоль ради вместо насчёт насчет внутри вне нет с со'
  ).split(' '),
);
/** And after these many: with one thing the word would be written otherwise. */
const MANY = new Set('в во на за через сквозь про под'.split(' '));

/** But "через года два" are two years. */
const A_FEW = /^\s(?:два|две|три|четыре|полтора)(?![а-яё])/i;

/** What the word before settles. */
export function ruled(sentence: string, { at, word, readings }: Doubt): string | null {
  const [, before = ''] = /([а-яё-]+)\s$/i.exec(sentence.slice(0, at)) ?? [];
  const isMany = MANY.has(before.toLowerCase()) && !A_FEW.test(sentence.slice(at + word.length));
  const number = ONE.has(before.toLowerCase()) ? 'one' : isMany ? 'many' : null;
  return (number && readings.find((reading) => reading.number === number)?.said) ?? null;
}

const ACUTE = '\u0301';

/** [said] with the capitals of [word]. */
export function writtenLike(word: string, said: string): string {
  const letters = [...said.replaceAll(ACUTE, '')].map((letter, at) => (/\p{Lu}/u.test(word[at]) ? letter.toUpperCase() : letter));
  const stress = said.indexOf(ACUTE);
  return stress < 0 ? letters.join('') : letters.toSpliced(stress, 0, ACUTE).join('');
}
