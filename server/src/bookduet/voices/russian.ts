import { goesOn } from '../texts/sentences';
import { isCutShort, type Piece } from './piece';
import { falls } from './questions';

// GigaEdge reads a sentence best at its natural length, and pauses at every comma, where a person often doesn't. These
// rules were tuned by ear on two chapters of Chekhov. An acute accent after a letter is its stress.

/** What fits, in the engine's own counting. Longer sentences lose their melody. */
const LONGEST = 180;
const AFTER_SENTENCE = 500;
/** Before "— сказал он". */
const AFTER_SPEECH = 300;
const AFTER_CLAUSE = 150;

// JavaScript's own \w and \b know only Latin letters.
const W = String.raw`[\p{L}\p{N}_\p{M}]`;
const START = String.raw`(?<![\p{L}\p{N}_\p{M}-])`;

const LETTERS: Record<string, string> = {
  ...Object.fromEntries(
    [...'бвгджзклмнпрстфхцчшщ'].map((letter, at) => [letter, 'бэ вэ гэ дэ жэ зэ ка эль эм эн пэ эр эс тэ эф ха цэ че ша ща'.split(' ')[at]]),
  ),
  ъ: 'твёрдый знак',
  ь: 'мягкий знак',
  ы: 'ы',
};
/** Also with a stress that somebody wrote down. */
const orStressed = (words: string): string => words.replace(/[аеёиоуыэюя]/g, '$&\u0301?');
const ASIDES = orStressed(
  'вероятно|наверное|наверно|конечно|кажется|пожалуй|видимо|по-видимому|очевидно|разумеется|впрочем|должно быть|может быть|быть может|стало быть|к счастью|к сожалению',
);

const LONE_SIGN = /(?<![\p{L}\p{N}_.-])([ъьы])(?![\p{L}\p{N}_-])/gu;
const LONE_INITIAL = /(?<![\p{L}\p{N}_.-])([БВГДЖЗКЛМНПРСТФХЦЧШЩ])\.(?=[,;:]|\s+\p{Ll})/gu;
const AND_COMMA = new RegExp(String.raw`${START}(и|а|но),\s+(?!\1(?!${W}))`, 'giu');
const THAT_COMMA = new RegExp(String.raw`${START}(что),\s+(?=когда|если|хотя|как|пока|чем|${ASIDES})`, 'giu');
const ASIDE_AMID = new RegExp(String.raw`(?<=${W}),\s+(${ASIDES}),\s+(?=${W})`, 'giu');
const ASIDE_AFTER = new RegExp(String.raw`${START}(и|а|но|что) (${ASIDES}),\s+(?=${W})`, 'giu');

/** Letters that stand alone get their names, and a comma goes where a reader wouldn't pause. */
function flowing(text: string): string {
  return text
    .replace(LONE_SIGN, (_, letter: string) => LETTERS[letter])
    .replace(LONE_INITIAL, (_, letter: string) => LETTERS[letter.toLowerCase()])
    .replace(AND_COMMA, '$1 ')
    .replace(THAT_COMMA, '$1 ')
    .replace(ASIDE_AMID, ' $1 ')
    .replace(ASIDE_AFTER, '$1 $2 ');
}

/** What a clause of its own often starts with. */
const CLAUSE_START = new RegExp(
  String.raw`^(?:и|а|но|что|чтобы|когда|котор${W}+|как|то|где|если|куда|потому|поэтому|сколько|как${W}{2,3}|пока|будто|точно|хотя|ведь|чем|ни)(?!${W})`,
  'iu',
);
const HANGING = new Set(['и', 'но', 'а', 'что', 'кто', 'когда']);
const words = (text: string): string[] => text.match(/[\p{L}\p{N}_\p{M}]+/gu) ?? [];

function measure(text: string): number {
  const said = (text.match(/[\p{L}\p{N}_\p{M}-]+/gu) ?? []).reduce((sum, word) => sum + word.replace(/\p{M}/gu, '').length + 3, 0);
  return said + 3 * (text.match(/[,.!?:«»"]/g) ?? []).length;
}

/** What it costs to end a piece at [at], where the mark is [mark]. */
function costOfCut(sentence: string, at: number, mark: string): number {
  // No more of it than counts: a sentence may have a thousand marks.
  const [before, after] = [sentence.slice(Math.max(0, at - LONGEST), at), sentence.slice(at, at + LONGEST)].map((part) =>
    part.replaceAll('\u0301', ''),
  );
  const startsClause = CLAUSE_START.test(after);
  // Two names in a row are a list, and cutting it in the middle is heard.
  const last =
    before
      .replace(/[, :]+$/, '')
      .split(/[,:]/)
      .at(-1) ?? '';
  const isList = !startsClause && [last, after.split(/[,:]/)[0]].some((part) => words(part).length < 2);
  const isHanging = HANGING.has((words(before).at(-1) ?? '').toLowerCase());
  const isStrong = mark === ':' || mark.includes('—');
  return (isList ? 40 : 0) + (isHanging ? 60 : 0) + (isStrong ? 0 : startsClause ? 2 : 25);
}

/** The cheapest way to cut a sentence into pieces that fit: few, at strong marks, none very short. */
function cut(sentence: string): string[] {
  if (measure(sentence) <= LONGEST) return [sentence];
  const marks = new Map([...sentence.matchAll(/([,:]|\s—)\s+/gu)].map((match) => [match.index + match[0].length, match[1]]));
  const points = [0, ...marks.keys(), sentence.length];
  const best = new Map<number, { cost: number; from: number }>([[0, { cost: 0, from: 0 }]]);
  for (const [index, end] of points.entries()) {
    // From the nearest back: once a piece is too long, so are all that start before it.
    for (const start of points.slice(0, index).reverse()) {
      const size = measure(sentence.slice(start, end));
      if (size > LONGEST) break;
      const before = best.get(start);
      if (!before || start >= end) continue;
      const mark = marks.get(end);
      const isEnd = end === sentence.length;
      const cost = before.cost + 10 + Math.max(0, 60 - size) / 4 + (isEnd || !mark ? 0 : costOfCut(sentence, end, mark));
      if (cost <= (best.get(end)?.cost ?? Infinity)) best.set(end, { cost, from: start });
    }
  }
  const pieces: string[] = [];
  for (let end = sentence.length; end > 0;) {
    const step = best.get(end);
    // Nowhere to cut: the engine does what it can.
    if (!step) return [sentence];
    pieces.unshift(sentence.slice(step.from, end).trim());
    end = step.from;
  }
  return pieces;
}

const BETWEEN_SENTENCES = /(?<=[.!?…;])\s+(?=[«—\p{L}\p{N}_+])|(?<=[.!?…]»)\s+(?=[«—А-ЯЁ+])/u;

const WHO_SAID_IT = /^—\s+\p{Ll}/u;

const marked = (question: string, mark: string): string => question.replace(/[!.…]*\?[?!.…]*(?=[»"”]?$)/, mark);

/** The sentences of [text], without the question marks that would lift the voice where it falls. */
function sentencesOf(text: string): string[] {
  const all: string[] = [];
  for (const sentence of text.split(BETWEEN_SENTENCES)) {
    const before = all.at(-1);
    if (before && WHO_SAID_IT.test(sentence) && falls(before)) all[all.length - 1] = `${marked(before, ',')} ${sentence}`;
    else if (before && goesOn(before) && !WHO_SAID_IT.test(sentence)) all[all.length - 1] = `${before} ${sentence}`;
    else all.push(sentence);
  }
  return all.map((sentence) => (falls(sentence) ? marked(sentence, /![?!.…]*[»"”]?$/.test(sentence) ? '!' : '') : sentence));
}

/** Whether there is anything GigaEdge can say. It refuses a text in other letters, and what else is asked with it. */
const canBeSaid = (text: string): boolean => /[а-яёa-z0-9]/i.test(text);

/** GigaEdge wants the stress before its vowel. */
const stressed = (text: string): string => text.replace(/([аеёиоуыэюя])\u0301/giu, '+$1').replaceAll('\u0301', '');

/** [text], a sentence or a paragraph, as GigaEdge is to be given it. */
export function russianPieces(text: string): Piece[] {
  const atEnd = isCutShort(text) ? AFTER_CLAUSE : AFTER_SENTENCE;
  return sentencesOf(text.trim())
    .map(flowing)
    .filter(canBeSaid)
    .flatMap((sentence, number, all) => {
      // Before a full stop "им" is taken for "имени". The engine puts one there itself.
      const pieces = cut(sentence.replace(/(?<=[\p{L}\p{N}_\p{M}])\.$/u, '')).filter(canBeSaid);
      const after = number === all.length - 1 ? atEnd : WHO_SAID_IT.test(all[number + 1]) ? AFTER_SPEECH : AFTER_SENTENCE;
      return pieces.map((piece, at) => ({ text: stressed(piece), pause: at === pieces.length - 1 ? after : AFTER_CLAUSE }));
    });
}
