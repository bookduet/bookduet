/** "3", "III", "Three", "третья", as the parts of a book are counted. */
const COUNT =
  '(?:\\d+|[ivx]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|first|second|third|fourth|fifth|' +
  'перв|втор|треть?|четв[её]рт|пят|шест|седьм|восьм|девят|десят)(?:ая|ый|ой|ья|ий)?(?!\\p{L})';
const WORD = '(?<!\\p{L})(?:part|pt|dis[ck]|cd|часть|ч|диск)';
const OF_ALL = '(?:\\s*(?:of|из|\\/)\\s*\\d+)?';
/** "(Disc 1 of 9)", "Part One", "Pt. II", "Часть первая", "первая часть" */
const PART = new RegExp(`[([]?${WORD}\\.?[\\s_-]*${COUNT}${OF_ALL}[)\\]]?|(?<!\\p{L})${COUNT}\\s+(?:part|часть)(?!\\p{L})`, 'giu');
const ROMAN_AT_END = /\s+[ivx]+\s*$/iu;
const FIRST = new RegExp(`[\\s,:.-]*(?:[([]?${WORD}\\.?\\s*(?:0*1|i|one|first|первая|первый)[)\\]]?|(?<!\\d)0+1)\\s*$`, 'iu');
const NUMBER_BEFORE = /^\s*\d{1,3}(?:\s*[.)-]+\s*|\s+)(?=\p{L})/u;

/** "Volume Two", "Том 1". Volumes are mostly books of their own, so this counts only for files that say nothing else. */
const VOLUME = new RegExp(`(?<!\\p{L})(?:vol|volume|том)\\.?[\\s_-]*${COUNT}`, 'giu');

export const withoutVolumes = (text: string) => text.replace(VOLUME, ' ');

/** "Overlord, Vol. 2", but nothing for "02 Volume Two", which doesn't say of what. */
export const volumeIn = (text: string) => (/\p{L}/u.test(withoutVolumes(text)) ? (text.match(VOLUME)?.join(' ') ?? '') : '');

const ONE = '(?:0*1|i|one|first|первая|первый)(?![\\p{L}\\d])';
const LATER = new RegExp(
  `(?:${WORD}|(?<!\\p{L})(?:vol|volume|том|book|книга))\\.?[\\s_-]*(?!${ONE})${COUNT}|^[^\\p{L}\\d]*(?!0*1(?!\\d))\\d{1,2}[^\\p{L}\\d]*$`,
  'iu',
);

/** "1965", "64 kbps", "50th Anniversary Edition", "Book 1", "Part 1 of 2" */
const NOTHING_NEW = new RegExp(
  `^(?:\\d{4}|\\d+\\s*kb\\p{L}*(?:/s)?|(?:.*\\P{L})?(?:edition|издание)|(?:un)?abridged|audiobook|аудиокнига|` +
    `(?:${WORD}|vol|volume|том|book|книга|chapter|глава|track|трек)\\.?\\s*${ONE}${OF_ALL})$`,
  'iu',
);

/** Whether what stands behind the name of a book says nothing of another one, as "Dune - Dune Messiah" and "Foundation, Vol. 2" do. */
export function saysNothingNew(more: string): boolean {
  const said = more.replace(/^[^\p{L}\d]+|[^\p{L}\d]+$/gu, '');
  return said === '' || NOTHING_NEW.test(said) || (isOfAChapter(said) && !LATER.test(more));
}

/** " (2 of 3)" */
export const isALaterOne = (more: string) => /^\s*[([]?\s*(?!0*1(?!\d))\d+\s*(?:of|из|\/)\s*\d+\s*[)\]]?\s*$/iu.test(more);

/** "Dune Chronicles": what an album may say behind the name of its first book without being another one. */
export const isOfASeries = (more: string) => OF_A_SERIES.test(more);
const OF_A_SERIES = /^[^\p{L}\d]*(?:trilogy|saga|chronicles|series|cycle|трилогия|сага|хроники|серия|цикл)[^\p{L}\d]*$/iu;

const END = '(?![\\p{L}\\d])';
/** "Vol. 2", "Book Two", "Том 2", "кн.2", "2 том" */
const CALLED = `(?:vol|volume|v|book|bk|том|т|книга|кн)\\.?[\\s_-]*(?!${ONE})${COUNT}|(?!0*1\\D)\\d{1,2}(?:-?[йя])?[\\s_]+(?:том|книга)${END}`;
/** Not "64 kbps", "10 hours", "50th", "1 of 2", "01-16" or "Copy 2". */
const BARE =
  '(?<!\\d\\s*[-.,\\u2013]\\s*|(?:of|из|copy|копия)[\\s_]*)(?:(?!0*1(?!\\d))\\d{1,2}(?![.,]\\d)(?![\\s_]*(?:k|kb|kbps|kbit|кбит|h|hours?|hrs?|min|ч|час(?:а|ов)?|мин|cds?|dis[ck]s?|of|из)(?!\\p{L}))' +
  `|[ivx]{2,}|[vx])${END}`;
/** "01-16" */
const RANGE = /(?<!\d)\d{1,3}\s*[-\u2013]\s*\d{1,3}(?!\d)/g;
const LATER_ONES = new RegExp(`(?<![\\p{L}\\d])(?:(${CALLED})|${BARE})`, 'giu');

export interface Volume {
  /** "Vol. 2", "2" */
  number: string;
  /** Whether it stands right behind the title, so that it surely is one of this title. */
  isNext: boolean;
}

/**
 * The number of a later volume in the name of a file, when it may be one of this title: "Overlord 2 - The Dark Warrior" is one of Overlord.
 * "Red Rising 2 - Golden Son", "Red Rising 2" and "Golden Son (Red Rising, Book 2)" are all of Golden Son.
 */
export function volumeOf(title: string, file: string, author: string): Volume | null {
  const name = withoutParts(file.replace(RANGE, ' '));
  const [known, by] = [wordsOf(title), new Set(wordsOf(author))];
  const wanted = wordsOf(title.replace(/\s+\S+/g, (word) => (isOfASeries(word) ? '' : word)));
  for (const found of name.matchAll(LATER_ONES)) {
    const number = found[0].trim();
    if (known.includes(wordsOf(number).at(-1)!)) continue;
    const before = name.slice(0, found.index);
    const after = name.slice(found.index + found[0].length);
    const bracket = /[([][^)\]]*$/.exec(before);
    // A second copy.
    if (/^[1-9]$/.test(number) && bracket?.[0] === '(' && /^\)\s*$/.test(after)) continue;
    const ofAnother = bracket && wordsOf(bracket[0]).length > 0 && !has(bracket[0], wanted);
    if (has(before, wanted)) {
      if (ofAnother) continue;
      const behind = wordsOf(before).slice(lastOf(before, wanted) + wanted.length);
      // "Golden Son, Book 2" mostly is Golden Son, the second of its series.
      return { number, isNext: !/^(?:b|кн)/i.test(number) && behind.every((word) => by.has(word) || word === 'by') };
    }
    // "02 - Golden Son" is in a list, but "Vol. 2" with only the author before it must be of what its tags say.
    const isFirst = !wordsOf(before).some((word) => !by.has(word));
    if (isFirst && (found[1] || (/\d/.test(number) && !has(after, wanted)))) return { number, isNext: false };
  }
  return null;
}

const wordsOf = (text: string): string[] => text.toLowerCase().match(/[\p{L}\d]+/gu) ?? [];
const has = (text: string, wanted: readonly string[]) => lastOf(text, wanted) >= 0;

function lastOf(text: string, wanted: readonly string[]): number {
  const words = wordsOf(text);
  return wanted.length === 0 ? -1 : words.findLastIndex((_, at) => wanted.every((word, n) => words[at + n] === word));
}

export const withoutParts = (text: string) => text.replace(PART, ' ');

/** What the titles of the parts of one book have in common. */
export const ofAllParts = (text: string) => withoutParts(text).replace(ROMAN_AT_END, ' ');

/** "01 Dune", "Dune 01" and "Dune, Part 1" are Dune, and "Foundation 2" is another book than Foundation. */
export const uncounted = (title: string) => title.replace(NUMBER_BEFORE, '').replace(FIRST, '').trim() || title;

const CHAPTER = '(?:track|chapter|part|глава|часть|трек|дорожка)';
const OPENING = '(?:intro|introduction|prologue|opening(?:\\s+credits)?|пролог|введение|вступление|предисловие)';
/** "Chapter 1: Emma", "Глава первая", "Prologue", "01"; but not "Introduction to Algorithms", "1984" or "11/22/63". */
const OF_A_CHAPTER = new RegExp(
  `^(?:\\P{L}*${CHAPTER}(?:[\\s.:#№_-]*$|[\\s.:#№_-]*${COUNT}.*)|\\P{L}*${OPENING}(?:\\P{L}*$|\\s*[:.-].*)|[^\\p{L}\\d]*\\d{0,3}[^\\p{L}\\d]*)$`,
  'iu',
);

export const isOfAChapter = (title: string) => OF_A_CHAPTER.test(title);
