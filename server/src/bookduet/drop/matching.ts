import { isAudioFormat } from '@bookorbit/types';

import { languageOf, likeness, plainWords, sameBook, tellingWords, titleKey, titlesAlike, type Likeness, type Name } from '../works/names';
import type { Shop } from './recording';

/** A book that was dropped: a text or a recording. */
export interface Dropped {
  names: Name[];
  /** Names that are enough to ask, and not to be sure. */
  hints?: Name[];
  isbns?: string[];
  language?: string | null;
  shop: Shop | null;
  /** Its name may be only that of its series. */
  isDoubtful?: boolean;
  formats: string[];
}

/** A book that is in the library. */
export interface InLibrary {
  id: number;
  title: string;
  authors: string[];
  isbns: string[];
  series: string | null;
  number: number | null;
  language: string | null;
  formats: string[];
}

/** It joins a book, is there already, or is a book of its own: for good, or until somebody says whether it is the same. */
export type Decision = { how: 'joined' | 'there' | 'asked'; bookId: number } | { how: 'own' };

/** Best to read along with first. */
const TEXTS = ['epub', 'kepub', 'fb2', 'azw3', 'azw', 'mobi'];
/** Fewer words are the title of several books, by different people. */
const TELLING_TITLE = 3;
/** "1" and "It" say nothing without an author. */
const TELLING_LETTERS = 6;
/** Actors who play a book don't read its text. */
const PLAYED =
  /(?<!\p{L})(?:bbc\s+radio|full[\s-]cast|dramati[sz]\p{L}+|radio\s+(?:play|drama)|инсценировк\p{L}*|(?:радио)?спектакл\p{L}*|радиопостановк\p{L}*)/iu;

export function decide(dropped: Dropped, library: readonly InLibrary[]): Decision {
  const judged = library.map((book) => ({ book, how: judge(dropped, book) }));
  const sure = judged.filter(({ how }) => how === 'sure').map(({ book }) => book);
  const there = sure.find((book) => !hasRoom(book, dropped));
  if (there) return { how: 'there', bookId: there.id };
  if (sure.length > 0) return { how: 'joined', bookId: sure.sort((a, b) => textOf(a) - textOf(b) || a.id - b.id)[0].id };
  const alike = (book: InLibrary) => Math.max(...dropped.names.map((name) => likeness(name.title, book.title)));
  const maybe = judged.filter(({ book, how }) => how === 'maybe' && hasRoom(book, dropped)).map(({ book }) => book);
  if (maybe.length > 0) return { how: 'asked', bookId: maybe.sort((a, b) => alike(b) - alike(a) || a.id - b.id)[0].id };
  return { how: 'own' };
}

/** One recording is enough for a book, and one file of each format. */
function hasRoom(book: InLibrary, { formats }: Dropped): boolean {
  if (formats.some(isAudioFormat)) return !book.formats.some(isAudioFormat);
  return !formats.some((format) => book.formats.includes(format));
}

function textOf(book: InLibrary): number {
  const best = TEXTS.findIndex((format) => book.formats.includes(format));
  return best < 0 ? TEXTS.length : best;
}

function judge(dropped: Dropped, book: InLibrary): Likeness {
  if (dropped.formats.some(isAudioFormat) && isPlay(dropped.names) !== isPlay(namesOf(book))) return 'no';
  const how = byName(dropped, book);
  const hinted = how === 'no' && sameBook({ names: dropped.hints ?? [] }, { names: namesOf(book) }) === 'sure';
  if (hinted || (how === 'sure' && dropped.isDoubtful)) return 'maybe';
  // Names are compared by their sound, so a translation can look like the book itself.
  if (how === 'sure' && !dropped.names.some(({ title }) => isCyrillic(title) === isCyrillic(book.title))) return 'maybe';
  const [spoken, written] = [languageOf(dropped.language), languageOf(book.language)];
  return how === 'sure' && spoken && written && spoken !== written ? 'maybe' : how;
}

function byName({ names, isbns, shop, formats }: Dropped, book: InLibrary): Likeness {
  const found = { names: namesOf(book), isbns: book.isbns };
  const how = sameBook({ names, isbns }, found);
  // Calibre numbers every book, so a number says something only with the name of its series.
  const isOther = shop?.series && book.series && ((book.number !== null && book.number !== shop.number) || !isInSeries(book, shop));
  if (how === 'sure') return isOther ? 'maybe' : how;
  if (names.every(({ title, author }) => (!author || book.authors.length === 0) && titleKey(title).length < TELLING_LETTERS)) return 'no';
  if (shop) {
    // Books are called "All These Worlds (Bobiverse Book 3)" where recordings are "All These Worlds: Bobiverse, Book 3".
    const title = `${shop.name} (${[shop.series, `Book ${shop.number}`].filter(Boolean).join(', ')})`;
    if (sameBook({ names: names.map((name) => ({ ...name, title })) }, found) === 'sure')
      return !isOther && isInSeries(book, shop) ? 'sure' : 'maybe';
  }
  if (how === 'maybe') return how;
  // Whoever reads it is often named as if they wrote it.
  const telling = names.some(({ title }) => titleKey(title).split(' ').length >= TELLING_TITLE && sameTitle(title, book.title));
  return telling && formats.some(isAudioFormat) ? 'maybe' : 'no';
}

const isCyrillic = (text: string) => /\p{Script=Cyrillic}/u.test(text);
const namesOf = ({ title, authors }: InLibrary): Name[] => (authors.length > 0 ? authors : ['']).map((author) => ({ title, author }));
const isPlay = (names: readonly Name[]) => names.some(({ title, author }) => PLAYED.test(`${title} ${author}`));

/** But for an apostrophe or a letter. */
function sameTitle(one: string, other: string): boolean {
  const alike = titlesAlike(one, other);
  return alike === 'sure' || (alike === 'maybe' && likeness(one, other) >= 0.9);
}

const BINDING = new Set(['of', 'and', 'in', 'on', 'to', 'for', 'from', 'with', 'book', 'series', 'и', 'в', 'на', 'из', 'о', 'книга', 'серия']);

/** Whether the book says it is in that series. Otherwise the name may be that of the series, and the book its first. */
function isInSeries(book: InLibrary, { name, series, number }: Shop): boolean {
  const known = new Set(plainWords(name));
  const words = tellingWords(plainWords(series ?? '')).filter((word) => !known.has(word) && !BINDING.has(word));
  if (words.length === 0) return number === 1 || book.number === number;
  const says = new Set(plainWords(`${book.title} ${book.series ?? ''}`));
  return words.some((word) => says.has(word));
}
