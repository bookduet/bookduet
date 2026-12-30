import { sameAuthor } from '../works/names';

/** Where a book is in a series. */
export interface PlaceIn {
  /** The same for each way to write the name. */
  key: string;
  /** None when a site only knows it in other languages. */
  name?: string;
  number: number;
}

/** A book that may be in series, in one of its own and in one of those around it. */
export interface Part {
  id: string;
  title: string;
  author: string;
  /** The same in every alphabet, when a site knows them. */
  authorId?: number | null;
  in: PlaceIn[];
}

/** One that was read, and when. */
export interface ReadPart extends Part {
  at: number;
}

export interface Next<T extends Part> {
  part: T;
  series: string;
  number: number;
  after: string;
}

type Writer = Pick<Part, 'author' | 'authorId'>;

const isBySame = (one: Writer, other: Writer) => (!!one.authorId && one.authorId === other.authorId) || sameAuthor(one.author, other.author) !== 'no';

interface Series extends Writer {
  key: string;
  name?: string;
  /** When a book of it was read last. */
  at: number;
  /** The furthest one. */
  last: { title: string; number: number };
}

/**
 * One for each series that the reader is in, the series they read last first. The app has the same rule in `NextReads`:
 * nothing when the very next part isn't among those that [waiting] has, as part 5 is no use without part 4.
 */
export function nextParts<T extends Part>(read: readonly ReadPart[], waiting: readonly T[]): Next<T>[] {
  const there = new Map<string, { part: T; place: PlaceIn }[]>();
  for (const part of waiting) for (const place of part.in) there.set(place.key, [...(there.get(place.key) ?? []), { part, place }]);
  const found = seriesOf(read).flatMap(({ key, name, last, ...writer }): Next<T>[] => {
    const next = (there.get(key) ?? [])
      .filter(({ part, place: { number } }) => number > last.number && number <= last.number + 1 && isBySame(part, writer))
      .sort((a, b) => a.place.number - b.place.number)[0];
    return next ? [{ part: next.part, series: next.place.name ?? name ?? key, number: next.place.number, after: last.title }] : [];
  });
  const seen = new Set<string>();
  return found.filter(({ part: { id } }) => !seen.has(id) && seen.add(id));
}

function seriesOf(read: readonly ReadPart[]): Series[] {
  const all = new Map<string, Series[]>();
  for (const { title, author, authorId, at, in: places } of read)
    for (const { key, name, number } of places) {
      const named = all.get(key) ?? all.set(key, []).get(key)!;
      const one = named.find((each) => isBySame(each, { author, authorId }));
      if (!one) named.push({ key, name, author, authorId, at, last: { title, number } });
      else {
        one.name ??= name;
        one.at = Math.max(one.at, at);
        if (number > one.last.number) one.last = { title, number };
      }
    }
  return [...all.values()].flat().sort((a, b) => b.at - a.at);
}
