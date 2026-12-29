import { naturalCompare } from '../../common/utils/natural-sort.utils';
import { ofAllParts, volumeIn, withoutParts, withoutVolumes } from './parts';

/** An audio file and what its tags say. */
export interface AudioFile {
  path: string;
  format: string;
  album: string | null;
  title: string | null;
  seconds: number;
}

/** These hold a whole book, with its chapters inside. Files of the others are mostly chapters. */
const WHOLE = new Set(['m4b', 'm4a']);
/** A chapter is shorter. */
const A_BOOK = 2 * 60 * 60;

const plain = (text: string) =>
  text
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
const album = (file: AudioFile) => plain(withoutParts(file.album ?? ''));
const stem = (file: Pick<AudioFile, 'path'>) => (file.path.split('/').pop() ?? '').replace(/\.[^.]+$/, '');
/** "Dune (1)" is a second copy that a browser or a desktop made, and no part. "1984" is a name. */
const NUMBER = /(?<![(\d])\d{1,3}(?!\d*\))(?!\d)/g;
/** The same, to ask once. */
const NUMBERED = new RegExp(NUMBER.source);
const unnumbered = (text: string) => plain(withoutParts(text).replace(NUMBER, ' '));
/** Lengths of the same recording from two shops differ by a moment. */
const A_MOMENT = 2;
const volumeOf = (file: AudioFile) => plain(volumeIn(file.title ?? '') || volumeIn(stem(file)));
/** What the files of one book have in common in their names. */
const nameOfAll = (path: string) => unnumbered(stem({ path }));
const isLong = (file: AudioFile) => file.seconds >= A_BOOK;

/**
 * Whether a file that can't be opened yet may be a part of this book: without its tags only the names can tell.
 * Files that lie in a folder together and aren't long are chapters, whatever they are called.
 */
export function mayBelong(path: string, book: readonly AudioFile[], loose: boolean): boolean {
  const name = stem({ path });
  const isLikeIt = (file: AudioFile) =>
    nameOfAll(file.path) === nameOfAll(path) ||
    (/\d/.test(name) && /\d/.test(stem(file)) && beforeNumber(stem(file)) === beforeNumber(name)) ||
    isIn(name, file.album ?? '');
  return book.some(isLikeIt) || (!loose && !book.every(isLong));
}

/** Whether these words, but for those in brackets, are in a name. */
function isIn(name: string, words: string): boolean {
  const wanted = plain(withoutParts(words.replace(/[([][^)\]]*[)\]]/g, ' ')));
  return wanted !== '' && ` ${plain(name)} `.includes(` ${wanted} `);
}

const beforeNumber = (name: string) => plain(name.split(/\d/)[0]);

/** The files of one folder as books, each with its files in order. BookOrbit takes all audio in a folder for one book. */
export function booksOf(files: readonly AudioFile[], loose = false): AudioFile[][] {
  const sorted = [...files].sort((a, b) => naturalCompare(a.path, b.path));
  return [...grouped(sorted, (file) => file.format).values()].flatMap((alike) => {
    if (WHOLE.has(alike[0].format)) return wholeBooks(alike, loose);
    // Nobody put these together, so only their names can.
    return loose
      ? [...grouped(alike, (file) => album(file) || unnumbered(stem(file))).values()]
          .flatMap((group) => (album(group[0]) ? [group] : byVolume(group)))
          .flatMap(chapters)
      : chapters(alike);
  });
}

/** Tags of chapters are often wrong, so they are one book unless it is plain that they aren't. */
function chapters(files: AudioFile[]): AudioFile[][] {
  const albums = grouped(files, album);
  const nameless = albums.get('') ?? [];
  const named = [...albums.values()].filter((group) => group !== nameless);
  if (files.length > 1 && named.length === files.length) return named;
  // Two books have two first chapters each.
  const places = named.map((group) => new Set(group.map(placeOf).filter(Boolean)));
  const twice = places.some((some, at) => places.slice(at + 1).some((others) => [...some].some((place) => others.has(place))));
  if (twice) return [...named, ...(nameless.length > 0 ? [nameless] : [])];
  if (!files.every(isLong)) return [files];
  // "Emma 3" without an album is of Emma, and "02 Volume Two" of whatever is beside it.
  const calledAlike = grouped(files, (file) => album(file) || unnumbered(withoutVolumes(stem(file))));
  return [...calledAlike.keys()].filter(Boolean).length <= 1 ? [files] : [...calledAlike.values()];
}

/** The number of a chapter, with the folder of its disc. */
function placeOf(file: AudioFile): string {
  const numbers = stem(file).match(NUMBER);
  return numbers ? `${file.path.slice(0, -stem(file).length - file.format.length - 1)}${numbers.map(Number).join('.')}` : '';
}

function wholeBooks(files: AudioFile[], loose: boolean): AudioFile[][] {
  return [...grouped(files, album).values()].flatMap(byVolume).flatMap((same) => (areParts(same, loose) ? [same] : same.map((file) => [file])));
}

/** A file with a whole volume is mostly a book of its own. */
function byVolume(files: AudioFile[]): AudioFile[][] {
  const volumes = grouped(files, volumeOf);
  return files.some(isLong) && [...volumes.keys()].filter(Boolean).length > 1 ? [...volumes.values()] : [files];
}

function areParts(files: AudioFile[], loose: boolean): boolean {
  if (files.length === 1) return true;
  const lengths = files.map((file) => file.seconds);
  if (Math.max(...lengths) - Math.min(...lengths) <= A_MOMENT) return false;
  if (files.every(isLong) && new Set(files.map((file) => unnumbered(ofAllParts(file.title ?? ''))).filter(Boolean)).size > 1) return false;
  if (
    files.every((file) => NUMBERED.test(stem(file)) || withoutParts(stem(file)) !== stem(file)) &&
    new Set(files.map((file) => unnumbered(stem(file)))).size === 1
  )
    return true;
  if (files.filter(isLong).length * 2 >= files.length) return false;
  return album(files[0]) !== '' || (!loose && files.every((file) => /^\d{1,3}(?!\d)/.test(stem(file))));
}

function grouped<T>(all: readonly T[], keyOf: (each: T) => string): Map<string, T[]> {
  const groups = new Map<string, T[]>();
  for (const each of all) {
    const key = keyOf(each);
    const group = groups.get(key);
    if (group) group.push(each);
    else groups.set(key, [each]);
  }
  return groups;
}
