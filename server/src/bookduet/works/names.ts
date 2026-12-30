import { distance } from 'fastest-levenshtein';

import { canonicalIsbn13 } from '../../common/text-match/isbn-normalize';
import { mainTitlePart, normalizeTitleText } from '../../common/text-match/title-match';

// How two ways of writing a title or a name are told to be the same, in Latin and Cyrillic letters alike.

/** A book as someone names it. The more is known, the surer the match. */
export interface Named {
  title: string;
  author: string;
  isbn?: string | null;
  language?: string | null;
}

export interface Name {
  title: string;
  author: string;
  language?: string | null;
}

/** What a site tells to recognise a book by. */
export interface Recognisable {
  names: Name[];
  /** Other spellings of the author's name. */
  authors?: string[];
  isbns?: string[];
}

export type Likeness = 'sure' | 'maybe' | 'no';

const LATIN: Record<string, string> = Object.fromEntries(
  (
    'а a б b в v г g д d е e ж zh з z и i к k л l м m н n о o п p р r с s т t у u ф f х h ц ts ч ch ш sh щ sch ъ  ы i ь  э e ю iu я ia ' +
    'і i є e ґ g ў u'
  )
    .split(/ (?=\p{Script=Cyrillic} )/u)
    .map((pair) => pair.split(' ') as [string, string]),
);

/** A Russian name has several Latin spellings, such as Dostoevsky, Dostoyevsky and Dostoevskii. These make them one. */
const SPELLINGS: [RegExp, string][] = [
  [/[yj]/g, 'i'],
  [/kh/g, 'h'],
  [/shch/g, 'sch'],
  [/ph/g, 'f'],
  [/ck/g, 'k'],
  [/w/g, 'v'],
  [/x/g, 'ks'],
  [/ie/g, 'e'],
  [/(.)\1+/g, '$1'],
];

const speltOneWay = (word: string) =>
  SPELLINGS.reduce(
    (spelt, [from, to]) => spelt.replace(from, to),
    word.replace(/\p{Script=Cyrillic}/gu, (letter) => LATIN[letter] ?? letter),
  );

/** The words of a text in plain Latin letters, spelt one way. */
export function plainWords(text: string): string[] {
  return normalizeTitleText(text).split(' ').map(speltOneWay).filter(Boolean);
}

const ARTICLES = new Set(['the', 'a', 'an']);

/** The same for every way to write a title: without case, accents, script, brackets or a leading article. */
export function titleKey(title: string): string {
  const bare = title.replace(/\s*[([][^)\]]*[)\]]/g, ' ');
  return titleWords(bare.trim() ? bare : title).join(' ');
}

/** The words of a title as keys have them: without the article it begins with. */
function titleWords(text: string): string[] {
  const words = plainWords(text);
  return words.length > 1 && ARTICLES.has(words[0]) ? words.slice(1) : words;
}

/** A word somebody looks for: as keys have it and, when that says too little, as it was typed. */
export interface SoughtWord {
  key: string;
  typed?: string;
}

/** Fewer letters, spelt one way or inside a word, are in too many names: "Wool" would be "Vol. 1" and "Wolf", and "War" "Howard". */
const TELLS_ENOUGH = 4;

/** Other scripts may have no spaces between words. */
const OF_WORDS = /^[\p{Script=Latin}\p{Script=Cyrillic}\d]+$/u;

/** The words of [titleWords], as they are looked for. One long word among them is enough to go by the keys alone. */
export function soughtWords(text: string): SoughtWord[] {
  const all = normalizeTitleText(text)
    .split(' ')
    .map((typed) => ({ key: speltOneWay(typed), typed }))
    .filter(({ key }) => key);
  const sought = all.length > 1 && ARTICLES.has(all[0].key) ? all.slice(1) : all;
  const tellsEnough = sought.some(({ key }) => key.length >= TELLS_ENOUGH);
  return sought.map(({ key, typed }) => (tellsEnough || !OF_WORDS.test(typed) ? { key } : { key, typed }));
}

/** The words that keys of titles and of authors both keep wherever they stand: no articles, no initials. */
export function tellingWords(words: readonly string[]): string[] {
  const telling = words.filter((word) => word.length > 1 && !ARTICLES.has(word));
  return telling.length > 0 ? telling : [...words];
}

/** The first of several authors. "Bulgakov, Mikhail" is one. */
function firstAuthor(author: string): string {
  const [first, ...others] = author.split(/\s*[;&/]\s*|\s+(?:and|и)\s+/u);
  const parts = first.split(/\s*,\s*/);
  return others.length === 0 && parts.length === 2 && plainWords(parts[0]).length === 1 ? first : parts[0];
}

function nameWords(author: string): string[] {
  const words = plainWords(firstAuthor(author)).filter((word) => !/^\d+$/.test(word));
  const long = words.filter((word) => word.length > 1);
  return [...new Set(long.length > 0 ? long : words)].sort();
}

/** The same for "Михаил Булгаков", "Mikhail Bulgakov" and "Bulgakov, Mikhail". */
export function authorKey(author: string): string {
  return nameWords(author).join(' ');
}

/** What is left of a name when its vowels are taken away, as they are what people misspell. */
export function authorSound(author: string): string {
  const words = plainWords(firstAuthor(author));
  return (words.at(-1) ?? '').replace(/[aeiou]/g, '');
}

export function sameAuthor(one: string, other: string): Likeness {
  const [few, many] = [nameWords(one), nameWords(other)].sort((a, b) => a.length - b.length);
  if (few.length === 0) return 'maybe';
  if (!few.every((word) => many.includes(word))) return 'no';
  return few.length > 1 || many.length === 1 ? 'sure' : 'maybe';
}

/** From 0 to 1: how alike two short texts are written. */
export function likeness(one: string, other: string): number {
  const [a, b] = [plainWords(one).join(' '), plainWords(other).join(' ')];
  return 1 - distance(a, b) / Math.max(a.length, b.length, 1);
}

const BRACKETS = /[([][^)\]]*[)\]]/g;
/** Another book than the one it is made from, or several books in one. Of two such books, each is another one again. */
const OTHER_BOOKS = [
  String.raw`graphic|comics?|manga|графическ\p{L}*|комикс\p{L}*`,
  'companion|guide|summary|workbook|cookbook|journal',
  String.raw`collection|box(?:ed)?\s+set|omnibus|stories|novels|повести|рассказы|сборник|собрание`,
  String.raw`young\s+(?:readers?['’]?s?|adult)\s+edition`,
].map((words) => new RegExp(`(?<!\\p{L})(?:${words})(?!\\p{L})`, 'iu'));
const SEVERAL = /\d\s*[-–]\s*\d/u;
/** "Ages 9-12" are no books. */
const AGES = /(?<!\p{L})age[sd]?\s+\d+(?:\s*[-–]\s*\d+|\+)?/giu;
const isOfOther = (subtitle: string) => SEVERAL.test(subtitle.replace(AGES, ' ')) || OTHER_BOOKS.some((rule) => rule.test(subtitle));
/** Words that say what kind of book it is, or praise it. */
const PRAISE = new RegExp(
  `(?<!\\p{L})(?:${[
    'novel|novella|thriller|memoir|sequel|best-?sell\\w*|gripping|edition|unabridged|short story|роман|повесть|издание',
    'netflix|apple\\s+tv|motion\\s+picture|now\\s+an?|award-winning|winner\\s+of|action-packed|laugh-out-loud|hilarious|perfect\\s+for',
    'from\\s+the\\s+(?:\\S+\\s+){0,6}(?:authors?|creators?|writers?)\\s+of',
  ].join('|')})(?!\\p{L})`,
  'iu',
);
/** "A Mystery" says what kind of book it is, and "The Mystery at Lilac Inn" is one of a series. */
const EXPLAINS =
  /^an?\s(?:.*\s)?mystery(?=$|[.,(])|^(?:how(?!\s+to\s)|why)\s|^(?:the|an?)\s+(?:\p{L}+\s+){0,3}(?:tale|story|history|biography|introduction|science|art|making)\s+(?:of|to|behind)\s/iu;
const VOLUME = 'book|vol\\.?|volume|part|книга|том|часть';
const IN_SERIES = new RegExp(`\\S\\s+(?:${VOLUME})\\s+\\S+$|^(?:\\p{L}\\S*\\s+){1,4}\\d{1,2}$`, 'iu');
/** "Volume 2", "Роман. Том 2": a part of the book, not its place in a series. */
const PART_OF_IT = new RegExp(`^(?:(?:an?\\s+)?(?:novel|роман)[.,]?\\s+)?(?:${VOLUME})\\s+\\S`, 'iu');
const ENGLISH = 'one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty';
const RUSSIAN =
  'перв втор трет четв пят шест седьм восьм девят десят одиннадцат двенадцат тринадцат четырнадцат пятнадцат шестнадцат семнадцат восемнадцат девятнадцат двадцат';
const NUMBERS = [ENGLISH, RUSSIAN].map((words) => words.split(' '));
/** "2", "II", "two" and "вторая". */
const NUMBER = String.raw`\d+|[ivx]+(?!\p{L})|(?:${NUMBERS[0].join('|')})(?!\p{L})|(?:${NUMBERS[1].join('|')})(?!надцат)`;
/** "Book 1 of Silo", "First in a space opera trilogy". "Book 1 of 4" is a part. */
const PLACE = new RegExp(
  `^(?:book|книга)\\s+(?:${NUMBER})\\s+(?:of|in|из)\\s+(?!${NUMBER})|^(?:the\\s+)?(?:first|second|third|fourth|fifth)\\s(?:.*\\s)?(?:in|of)\\s.*(?<!\\p{L})(?:series|trilogy|saga)(?!\\p{L})`,
  'iu',
);
/** "Book Four", "Book IV", "Книга вторая" */
const NUMBERED = new RegExp(`(?<!\\p{L})(?:${VOLUME})\\s+(${NUMBER})|\\d+`, 'giu');
/** One letter alone may be anything, as in "Malcolm X". */
const ROMAN = /(?<![\p{L}\p{N}])[IVX]{2,}(?![\p{L}\p{N}])/gu;
/** In brackets "Book 2" is mostly a place in a series, and "Volume 2" is not. */
const PART_INSIDE = new RegExp(`^(?:vol\\.?|volume|part|том|часть)\\s+(?:${NUMBER}|[a-z](?!\\p{L}))`, 'iu');
/** "(Trilogy)" is all of it, and "(Wool Trilogy)" says where this one belongs. The same goes for a collection. */
const ALL_OF_IT = /^(?:(?:the|complete|whole|entire|full)\s+)*(?:trilogy|series|трилогия)$/iu;
const OF_PUBLISHER =
  /(?<!(?:^|\s)(?:the|an?|complete|full|entire|whole|short|story|stories|books?|novels?|poetry|essays?|comics?|graphic|\d+))\s+collection$/iu;
/** "(Hitchhiker's Guide to the Galaxy, #1)" */
const PLACE_IN_SERIES = /#\s*\d/u;

/** What the brackets of a title say that it is, instead of the book itself. Empty for the book itself. */
function otherIn(title: string): string {
  const inside = (title.match(BRACKETS) ?? []).map((each) => each.slice(1, -1).trim()).filter((each) => !PLACE_IN_SERIES.test(each));
  const said = [...OTHER_BOOKS, SEVERAL, ALL_OF_IT, PART_INSIDE].filter((rule) => inside.some((each) => rule.test(each.replace(OF_PUBLISHER, ''))));
  return said.map(String).join(' ');
}

/** Whether a subtitle only says what kind of book it is, or its place in a series, and so is no part of its name. */
function describes(subtitle: string): boolean {
  if (isOfOther(subtitle)) return false;
  if (PLACE.test(subtitle)) return true;
  if (PART_OF_IT.test(subtitle)) return false;
  return PRAISE.test(subtitle) || EXPLAINS.test(subtitle) || IN_SERIES.test(subtitle);
}

/** Long enough to be no name, most of the time: after the name of a series it is one, as in "Narnia: The Lion, the Witch and the Wardrobe". */
function mayDescribe(subtitle: string): boolean {
  const words = subtitle.split(/\s+/).length;
  const long = (/^an?\s/i.test(subtitle) && words >= 4) || (words >= 6 && !/\d/.test(subtitle));
  return describes(subtitle) || (long && !isOfOther(subtitle) && !PART_OF_IT.test(subtitle));
}

/** A title as the book is called, and what a shop or a file adds to it: behind it, and in brackets. */
function apart(title: string, isAdded = describes): { bare: string; behind: string; inside: string } {
  const outside = title
    .replace(/\s*[([][^)\]]*[)\]]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  if (!outside) return { bare: title, behind: '', inside: '' };
  const inside = (title.match(BRACKETS) ?? []).join(' ');
  let [bare, behind] = [outside, ''];
  for (;;) {
    const [, name, subtitle] = /^(.*\S)(?:\s*:(?!\d)\s*|\s+[-–—]\s+)(\S.*)$/u.exec(bare) ?? [];
    if (!name || !isAdded(subtitle)) return { bare, behind, inside };
    [bare, behind] = [name, `${subtitle} ${behind}`];
  }
}

/** "The Academy" for "The Academy (The Survivors Book Ten)", and "Queste" for "Queste: Septimus Heap Book 4". For searching. */
export function bareTitle(title: string): string {
  return apart(title, mayDescribe).bare;
}

/**
 * The title without what a shop adds to it, as long as nobody could take it for another book then. A number is no doubt
 * when it comes with the name of the series.
 */
export function plainTitle(title: string, series: string | null = null): string {
  const name = series ? withoutPlaceIn(title, series) : title;
  const bare = bareTitle(name);
  return titlesAlike(name, bare) === 'sure' ? bare : name;
}

/** "Time of Silence" for "Time of Silence: Hunter 2" and "The Hunter". */
function withoutPlaceIn(title: string, series: string): string {
  const name = series.replace(/^the\s+|\s+(?:series|saga|trilogy)$/gi, '').replace(/[.*+?^${}()|[\]\\]/g, String.raw`\$&`);
  if (!name) return title;
  const place = String.raw`(?:the\s+)?${name},?\s+(?:(?:${VOLUME})\s+)?(?:${NUMBER})`;
  return title.replace(new RegExp(String.raw`(?<=\S)(?:\s*:|\s+[-–—])\s+${place}(?=$|\s+[-–—(])`, 'giu'), '');
}

/** One author finds more than several. "Аркадий и Борис Стругацкие" stay together, as the first alone has no surname. */
function searchedAuthor(author: string): string {
  const [together] = author.split(/\s*[;/]/);
  const first = firstAuthor(together);
  return plainWords(first).length === 1 ? together : first;
}

const MOST_SEARCHED = 2;

/** What to type into a site's search. More words than the name of the book and one author find nothing. */
export function searchedBy(names: readonly Name[]): Name[] {
  const short = names.map((name) => ({ title: bareTitle(name.title), author: searchedAuthor(name.author), language: name.language }));
  const key = ({ title, author }: Name) => `${titleKey(title)}|${authorKey(author)}`;
  return short.filter((name, at) => short.findIndex((other) => key(other) === key(name)) === at).slice(0, MOST_SEARCHED);
}

/** The numbers in a text, one after the other: "2" for "Book 2", "Book II" and "Книга вторая". */
function numbers(text: string): string {
  const all = [...text.matchAll(NUMBERED)].map(([all, number]) => valueOf(number ?? all));
  return all.join(' ');
}

function valueOf(number: string): number {
  const small = number.toLowerCase();
  if (/^\d/.test(small)) return Number(small);
  const word = Math.max(...NUMBERS.map((words) => words.indexOf(small)));
  if (word >= 0) return word + 1;
  const worth = [...small].map((letter) => ({ i: 1, v: 5, x: 10 })[letter] ?? 0);
  return worth.reduce((sum, each, at) => sum + (each < (worth[at + 1] ?? 0) ? -each : each), 0);
}

/** Also "Rocky II". Behind a title it may say anything: "A Novel of World War II". */
const numbersOfName = (name: string) => numbers(name.replace(ROMAN, (roman) => String(valueOf(roman))));
/** Beside the title, the year or the count of an edition, whom it is for and how it sells say nothing of the volume. */
const EDITION =
  /\d{4,}|\d+(?:st|nd|rd|th|-?\p{L}{1,2})\s+(?:\p{L}+\s+)?(?:edition|ed\b|anniversary|издани)|\bseasons?\s+\d+|(?:#|\bno\.?|\bnumber)\s*\d+\s+(?=(?:\S+\s+){0,5}best-?sell)/giu;
const ofVolume = (added: string) => added.replace(AGES, ' ').replace(EDITION, ' ');

/** Whether two titles have different numbers of a volume. "Catch-22 (Catch-22, #1)" and "Catch-22" don't: one only says less. */
function otherVolume(one: string, other: string): boolean {
  const [[bareA, addedA], [bareB, addedB]] = [one, other].map((title) => {
    const { bare, behind, inside } = apart(title);
    return [numbersOfName(bare), numbers(ofVolume(`${behind} ${inside}`))];
  });
  const differ = (a: string, b: string) => !!a && !!b && a !== b;
  if ((bareA && bareB) || (addedA && addedB)) return differ(bareA, bareB) || differ(addedA, addedB);
  return differ(bareA || addedA, bareB || addedB);
}

/** A subtitle may be missing and a letter may be wrong, but volume 2 isn't volume 3. */
export function titlesAlike(one: string, other: string): Likeness {
  const likeness = namesAlike(one, other);
  return otherIn(one) === otherIn(other) ? likeness : weaker(likeness, 'maybe');
}

function namesAlike(one: string, other: string): Likeness {
  const [a, b] = [titleKey(one), titleKey(other)];
  if (!a || !b) return 'no';
  if (a === b) return otherVolume(one, other) ? 'no' : 'sure';
  const [apartA, apartB] = [apart(one), apart(other)];
  const [bareA, bareB] = [titleKey(apartA.bare), titleKey(apartB.bare)];
  if (bareA === bareB) {
    if (otherVolume(one, other)) return 'no';
    // Two books of a series may differ only in how they are described.
    if (a !== bareA && b !== bareB) return 'maybe';
    // "Queste: Septimus Heap Book 4" is Queste, and "The Dark Tower: Wizard and Glass Book 4" isn't The Dark Tower.
    const numbered = [apartA, apartB].filter(({ behind }) => !PLACE.test(behind) && numbers(ofVolume(behind)));
    return numbered.length === 0 || (numbers(apartA.inside) && numbers(apartB.inside)) ? 'sure' : 'maybe';
  }
  if (numbers(a) !== numbers(b)) return 'no';
  const [mainA, mainB] = [titleKey(mainTitlePart(one)), titleKey(mainTitlePart(other))];
  return mainA === b || mainB === a || likeness(one, other) >= 0.85 ? 'maybe' : 'no';
}

const RANK: Record<Likeness, number> = { no: 0, maybe: 1, sure: 2 };
const weaker = (a: Likeness, b: Likeness) => (RANK[a] < RANK[b] ? a : b);
const surest = (all: Likeness[]) => all.reduce<Likeness>((best, each) => (RANK[each] > RANK[best] ? each : best), 'no');

const writers = (book: Recognisable) => [...book.names.map((name) => name.author), ...(book.authors ?? [])].filter(Boolean);
const isCyrillic = (text: string) => /\p{Script=Cyrillic}/u.test(text);

/** Whether a name in one script may be the other in the other: Желязны is Zelazny, though no letter table says so. */
function soundsLike(one: string, other: string): boolean {
  return isCyrillic(one) !== isCyrillic(other) && nameWords(one).some((a) => nameWords(other).some((b) => likeness(a, b) >= 0.5));
}

/** Whether a book found by its ISBN can be the one asked for. Files carry wrong numbers, and one is often printed on a whole set. */
export function byNumber(asked: Recognisable, found: Recognisable): boolean {
  const [askedFor, wrote] = [writers(asked), writers(found)];
  const same = (one: string, other: string) => sameAuthor(one, other) !== 'no' || soundsLike(one, other);
  const author = askedFor.length === 0 || wrote.length === 0 || askedFor.some((one) => wrote.some((other) => same(one, other)));
  return author && asked.names.some((one) => found.names.some((other) => !otherVolume(one.title, other.title)));
}

/** Whether what a site found is the book that was asked for. Only "sure" may give it a score. */
export function sameBook(asked: Recognisable, found: Recognisable): Likeness {
  const isbns = new Set(isbnsOf(asked.isbns));
  if (isbnsOf(found.isbns).some((isbn) => isbns.has(isbn)) && byNumber(asked, found)) return 'sure';
  const [askedFor, wrote] = [writers(asked), writers(found)];
  const nobody = askedFor.length === 0 || wrote.length === 0;
  const author = nobody ? 'maybe' : surest(askedFor.flatMap((one) => wrote.map((other) => sameAuthor(one, other))));
  if (author === 'no') return 'no';
  return weaker(author, surest(asked.names.flatMap((one) => found.names.map((other) => titlesAlike(one.title, other.title)))));
}

/** The first of what a site found that surely is the book. */
export function theBook<T extends Recognisable>(asked: Recognisable, found: T[]): T | undefined {
  return found.find((each) => sameBook(asked, each) === 'sure');
}

export function isbnsOf(isbns: readonly (string | null | undefined)[] = []): string[] {
  return [...new Set(isbns.flatMap((isbn) => canonicalIsbn13(isbn) ?? []))];
}

/** Two letters for a language, from "eng", "ru-RU", "English" or "русский". Null when it isn't one. */
export function languageOf(language: string | null | undefined): string | null {
  const given = language?.trim().toLowerCase();
  if (!given) return null;
  const named = languageNames().get(given);
  if (named) return named;
  try {
    const code = new Intl.Locale(given.replaceAll('_', '-')).language;
    return code.length === 2 ? code : null;
  } catch {
    return null;
  }
}

let names: Map<string, string> | undefined;

function languageNames(): Map<string, string> {
  const codes = 'ar be bg cs da de el en es et fi fr he hi hr hu hy it ja ka kk ko lt lv nl no pl pt ro ru sk sl sr sv tr uk zh'.split(' ');
  names ??= new Map(
    ['en', 'ru'].flatMap((shown) => {
      const name = new Intl.DisplayNames([shown], { type: 'language' });
      return codes.map((code) => [(name.of(code) ?? code).toLowerCase(), code] as [string, string]);
    }),
  );
  return names;
}
