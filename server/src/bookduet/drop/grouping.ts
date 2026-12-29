import { naturalCompare } from '../../common/utils/natural-sort.utils';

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
/** "(Disc 1)", "CD2", "Part 3", "Часть 1" */
const PART = /[([]?(?<!\p{L})(?:dis[ck]|cd|part|pt|диск|часть|ч)\.?[\s_-]*\d+(?:\s*(?:of|из|\/)\s*\d+)?[)\]]?/giu;

const plain = (text: string) =>
  text
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
const album = (file: AudioFile) => plain((file.album ?? '').replace(PART, ' '));
const stem = (file: AudioFile) => (file.path.split('/').pop() ?? '').replace(/\.[^.]+$/, '');
/** "Dune (1)" is a second copy that a browser or a desktop made, and no part. */
const unnumbered = (file: AudioFile) =>
  plain(
    stem(file)
      .replace(PART, ' ')
      .replace(/(?<![(\d])\d+(?!\d*\))/g, ' '),
  );

/** The files of one folder as books, each with its files in order. BookOrbit takes all audio in a folder for one book. */
export function booksOf(files: readonly AudioFile[]): AudioFile[][] {
  const sorted = [...files].sort((a, b) => naturalCompare(a.path, b.path));
  const formats = [...grouped(sorted, (file) => file.format).values()];
  return formats.flatMap((alike) => (WHOLE.has(alike[0].format) ? wholeBooks(alike) : chapters(alike)));
}

/** Tags of chapters are often wrong, so they are one book unless each file names another. */
function chapters(files: AudioFile[]): AudioFile[][] {
  const named = new Set(files.map(album).filter(Boolean));
  return files.length > 1 && named.size === files.length ? files.map((file) => [file]) : [files];
}

function wholeBooks(files: AudioFile[]): AudioFile[][] {
  return [...grouped(files, album).values()].flatMap((same) => (areParts(same) ? [same] : same.map((file) => [file])));
}

function areParts(files: AudioFile[]): boolean {
  if (files.length === 1) return true;
  if (new Set(files.map((file) => Math.round(file.seconds))).size === 1) return false;
  const numbered = files.every((file) => /\d/.test(stem(file)));
  if (numbered && new Set(files.map(unnumbered)).size === 1) return true;
  return album(files[0]) !== '' && files.every((file) => file.seconds < A_BOOK);
}

function grouped<T>(all: readonly T[], keyOf: (each: T) => string): Map<string, T[]> {
  const groups = new Map<string, T[]>();
  for (const each of all) groups.set(keyOf(each), [...(groups.get(keyOf(each)) ?? []), each]);
  return groups;
}
