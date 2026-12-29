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
