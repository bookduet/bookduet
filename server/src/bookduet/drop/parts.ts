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

/** Whether the volume in the name of a file is one of this title: "Author - Overlord Vol 2", but not "Overlord Vol 2 - The Dark Warrior" for the latter. */
export function isVolumeOf(title: string, file: string, author: string): boolean {
  const words = (text: string) =>
    ` ${
      text
        .toLowerCase()
        .match(/[\p{L}\d]+/gu)
        ?.join(' ') ?? ''
    } `;
  const before = words(file.slice(0, Math.max(0, file.search(VOLUME))));
  const by = `${words(`by ${author}`)}`;
  const wanted = words(
    title
      .split(/\s+/)
      .filter((word, at) => at === 0 || !isOfASeries(word))
      .join(' '),
  );
  return (
    wanted.trim() !== '' && (before.endsWith(wanted) || (author !== '' && before.endsWith(by) && before.slice(0, 1 - by.length).endsWith(wanted)))
  );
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
