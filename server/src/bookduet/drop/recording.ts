import type { Name } from '../works/names';

/** What there is to know a recording by. */
interface Given {
  album: string | null;
  title: string | null;
  author: string | null;
  /** The name of its first file. */
  file: string;
  /** The folder it came in, unless that holds other books too. */
  folder: string | null;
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
  shop: Shop | null;
}

const IN_BRACKETS = /\s*[([][^)\]]*[)\]]/g;
const UNABRIDGED = /\s*[([]\s*(?:un)?abridged\s*[)\]]\s*$/i;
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
  const [album, tagged, author] = [given.album, given.title, given.author].map((text) => readable(text ?? '').trim());
  // Of chapters the title is that of the chapter, so it only helps when there is nothing better, or when it says more.
  const titles = [album, tagged.toLowerCase().startsWith(bare(album).toLowerCase()) ? tagged : ''].filter(Boolean);
  const place = fromPath(given.folder ?? given.file.replace(/\.[^.]+$/, ''));
  if (titles.length === 0) titles.push(place.title);
  const by = author || place.author;
  const names = [...new Set(titles)].map((title) => ({ title, author: by }));
  const shop = titles.map(shopName).find(Boolean) ?? null;
  return { title: shop && !album.includes('(') ? shop.name : bare(titles[0]), author: by, names, shop };
}

const bare = (title: string) => title.replace(UNABRIDGED, '').trim();

/** "Roger Zelazny - Amber Book 05 - The Courts of Chaos (Unabridged)": who wrote it comes first, and its name last. */
function fromPath(name: string): { title: string; author: string } {
  const spaced = name.replaceAll('_', ' ').replace(/\s+/g, ' ');
  const parts = (spaced.replace(IN_BRACKETS, ' ').trim() || spaced)
    .split(/\s+-\s*|(?<=\d)-\s+/)
    .map((part) => part.trim())
    .filter(Boolean);
  return { title: parts.at(-1) ?? name, author: parts.length > 1 ? parts[0] : '' };
}

/** Old Russian tags are in an encoding they don't name, and come out as "Äîñòîåâñêèé". */
function readable(text: string): string {
  if (text.includes('\ufffd')) return '';
  const letters = text.replace(/[^\p{L}]/gu, '');
  const strange = letters.replace(/[^À-ÿ¸¨]/g, '');
  if (letters.length === 0 || strange.length / letters.length < 0.8 || /[^\0-\xff]/.test(text)) return text;
  return new TextDecoder('windows-1251').decode(Buffer.from(text, 'latin1'));
}
