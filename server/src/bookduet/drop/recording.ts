import { titlesAlike, type Name } from '../works/names';
import { isALaterOne, isOfAChapter, isOfASeries, saysNothingNew, uncounted, volumeIn, volumeOf, withoutVolumes } from './parts';

/** What there is to know a recording by. */
interface Given {
  album: string | null;
  title: string | null;
  author: string | null;
  /** The name of its first file. */
  file: string;
  /** The folder it came in, unless that holds other books too. */
  folder: string | null;
  /** Whether it is one file, so that its title is that of the book and not of a chapter. */
  alone: boolean;
}

/** A series and a number behind the name, as shops of audiobooks write them. */
export interface Shop {
  name: string;
  series: string | null;
  number: number;
}

export interface Recording {
  title: string;
  author: string;
  /** Every name it may go by. */
  names: Name[];
  /** Names that may be of its series: enough to ask, and not to be sure. */
  hints: Name[];
  shop: Shop | null;
  /** Its file may be of a later volume that its tags don't name, so it is never sure what book it is of. */
  isDoubtful: boolean;
}

const IN_BRACKETS = /\s*[([][^)\]]*[)\]]/g;
const UNABRIDGED = /\s*[([]\s*(?:un)?abridged\s*[)\]]\s*$/i;
/** "Emma CD1", "Emma - Disc 1 of 9" */
const ON_DISC = /[\s,:-]*[([]?(?<!\p{L})(?:dis[ck]|cd|диск)\.?\s*\d+(?:\s*(?:of|из|\/)\s*\d+)?[)\]]?\s*$/iu;
/** "All These Worlds: Bobiverse, Book 3", "The Spook's Curse: Book 2" */
const IN_SERIES = /^(.+):\s*(?:([^:]+?),?\s+)?(?:book|книга)\s+(\d+(?:\.\d+)?)$/iu;
/** "Harry Potter and the Philosopher's Stone, Book 1" */
const NUMBERED = /^([^:]+),\s*(?:book|книга)\s+(\d+(?:\.\d+)?)$/iu;

export function shopName(title: string): Shop | null {
  const [, name, series, number] = IN_SERIES.exec(title) ?? [];
  if (name) return { name: name.trim(), series: series ?? null, number: Number(number) };
  const [, alone, at] = NUMBERED.exec(title) ?? [];
  return alone ? { name: alone.trim(), series: null, number: Number(at) } : null;
}

export function recordingOf(given: Given): Recording {
  const [album, tagged, author] = [given.album, given.title, given.author].map((text) => bare(readable(text ?? '').trim()));
  const place = fromPath(given.folder ?? given.file.replace(/\.[^.]+$/, ''));
  const own = given.alone && !isOfAChapter(tagged) ? tagged : '';
  // An album that says more than the title is believed, as the short one may only be the series: "Red Rising 2 - Golden Son".
  const apart = album.toLowerCase().startsWith(own.toLowerCase()) && !isOfASeries(album.slice(own.length)) ? [[album], [own]] : [[own], [album]];
  const [titles, series] = own && album && !areSame(album, own, author) ? apart : [[album, own].filter(Boolean), []];
  if (titles.length === 0) titles.push(place.title);
  // "Overlord, Vol. 2.m4b" may be tagged as "Overlord".
  const named = given.file.replace(/\.[^.]+$/, '');
  const isKnown = !given.alone || titles.some((title) => volumeIn(title) || shopName(title));
  const later = isKnown ? [] : titles.flatMap((title) => volumeOf(title, named, author) ?? []);
  const next = later.find(({ isNext }) => isNext);
  const isOfIt = next || titles.some((title) => titlesAlike(withoutVolumes(named), title) === 'sure');
  const volume = isKnown || !isOfIt ? '' : volumeIn(named) || (next ?? later[0])?.number;
  const isDoubtful = !volume && later.length > 0;
  if (volume) {
    series.push(...titles);
    titles.splice(0, titles.length, ...titles.map((title) => `${title}, ${volume}`));
  }
  const by = author || place.author;
  const byThem = (all: string[]) => [...new Set(all)].map((title) => ({ title, author: by }));
  const shop = titles.map(shopName).find(Boolean) ?? null;
  return { title: shop?.name ?? titles[0], author: by, names: byThem(titles), hints: byThem(series), shop, isDoubtful };
}

const bare = (title: string) => title.replace(UNABRIDGED, '').replace(ON_DISC, '').replace(UNABRIDGED, '').trim() || title;

/** Whether an album and a title name the same book, or one of them only says more about it. */
function areSame(album: string, title: string, author: string): boolean {
  const [one, other] = [album, title].map((name) => uncounted(withoutAuthor(shopName(name)?.name ?? name, author)));
  const [short, long] = one.length < other.length ? [one, other] : [other, one];
  const more = long.toLowerCase().startsWith(short.toLowerCase()) ? long.slice(short.length) : null;
  if (more !== null && isALaterOne(more)) return false;
  if (titlesAlike(one, other) === 'sure') return true;
  return more !== null && /^\s*[-\u2013\u2014([,]/.test(more) && saysNothingNew(more);
}

/** "Frank Herbert - Dune", "Dune by Frank Herbert" */
function withoutAuthor(title: string, author: string): string {
  const [name, by] = [title.toLowerCase(), author.toLowerCase()];
  if (!by) return title;
  if (name.startsWith(by) && /^\s*[-\u2013\u2014:]/.test(title.slice(by.length)))
    return title.slice(by.length).replace(/^[\s:\u2013\u2014-]+/, '') || title;
  return name.endsWith(by) ? title.slice(0, -by.length).replace(/(?:\s+by\s+|\s*[-\u2013\u2014([,]\s*)$/i, '') || title : title;
}

/** "Roger Zelazny - Amber Book 05 - The Courts of Chaos (Unabridged)": who wrote it comes first, and its name last. */
function fromPath(name: string): { title: string; author: string } {
  const spaced = name.replaceAll('_', ' ').replace(/\s+/g, ' ');
  const parts = (spaced.replace(IN_BRACKETS, ' ').trim() || spaced)
    .split(/\s+[-\u2013\u2014]\s*|(?<=\d)-\s+/)
    .map((part) => part.trim())
    .filter((part, at, all) => part && (all.length === 1 || !/^\d{1,3}$/.test(part)));
  return { title: parts.at(-1) ?? name, author: parts.length > 1 ? parts[0] : '' };
}

/** Old Russian tags are in an encoding they don't name, and come out as "Äîñòîåâñêèé". */
export function readable(text: string): string {
  if (text.includes('\ufffd')) return '';
  const letters = text.replace(/[^\p{L}]/gu, '');
  const strange = letters.replace(/[^À-ÿ¸¨]/g, '');
  if (letters.length === 0 || strange.length / letters.length < 0.8 || /[^\0-\xff]/.test(text)) return text;
  return new TextDecoder('windows-1251').decode(Buffer.from(text, 'latin1'));
}
