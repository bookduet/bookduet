import { elementsOf, isOfLinks, wordsOf } from '../documents';
import type { Part } from './kindle';
import type { KindleFile } from './kindle-file';

// The old kind: one long HTML text, whose links are numbers of bytes in it.

const PAGE_BREAK = /<[ \t-\r]*(?:mbp:)?pagebreak[^>]*>/gi;
const TAG = /<[^<>]+>/g;
const PLACE = /filepos=['"]?(\d+)/gi;
const GUIDE = /<reference\b[^>]*>/gi;
const GUIDE_TYPE = /\btype=['"]?([^'">]*)/i;

const LARGEST = 2 ** 31 - 1;

/** The page cuts the text at its page breaks, and puts an element where a link leads. */
export async function oldParts(book: KindleFile): Promise<Iterable<Part>> {
  const bytes = await book.bytes();
  // A letter for each byte, so that places in both are the same.
  const tags = untilTheLastTag(bytes.toString('latin1'));
  const ends = [...Array.from(tags.matchAll(PAGE_BREAK), ({ index }) => index), bytes.length];
  const texts = textsOf(book, bytes, ends, linksIn(tags));

  /** The first that ends behind the place. */
  const partAt = (place: number) => ends.findIndex((end) => end > place);
  const contents = Array.from(tags.matchAll(GUIDE), ([tag]) => tag)
    .filter((tag) => GUIDE_TYPE.exec(tag)?.[1].toLowerCase().includes('toc'))
    .map((tag) => numberOf(placeIn(tag)))
    .find((place) => place !== null);
  const list = contents === undefined ? -1 : partAt(contents);
  const starts = new Map<number, Map<string, string>>();
  for (const link of list < 0 ? [] : elementsOf(texts[list], 'a[filepos]')) {
    const name = link.getAttribute('filepos')!;
    const place = numberOf(name);
    const title = wordsOf(link).trim();
    if (place === null || !title) continue;
    const at = partAt(place);
    starts.set(at, (starts.get(at) ?? new Map<string, string>()).set(`filepos${name}`, title));
  }
  return texts.map((text, index) => ({
    text,
    isSkipped: index === list && isOfLinks(text),
    starts: new Map([['id', starts.get(index) ?? new Map<string, string>()]]),
  }));
}

function textsOf(book: KindleFile, bytes: Buffer, ends: number[], links: { place: number; name: string }[]): string[] {
  let next = 0;
  let at = 0;
  return ends.map((end) => {
    let text = '';
    for (; next < links.length && links[next].place < end; next++) {
      const { place, name } = links[next];
      text += `${book.text(bytes.subarray(at, place))}<a id="filepos${name}"></a>`;
      at = place;
    }
    text += book.text(bytes.subarray(at, end));
    at = end;
    const tags = untilTheLastTag(text);
    return tags.replace(PAGE_BREAK, '') + text.slice(tags.length);
  });
}

function linksIn(tags: string): { place: number; name: string }[] {
  const names = new Set(Array.from(tags.matchAll(TAG), ([tag]) => placeIn(tag)));
  return [...names]
    .flatMap((name) => {
      const place = numberOf(name);
      return name === undefined || place === null ? [] : [{ place, name }];
    })
    .sort((one, other) => one.place - other.place);
}

/** Behind it there may be much that begins like a tag. Each search for the end of one would go through all of it. */
const untilTheLastTag = (text: string) => text.slice(0, text.lastIndexOf('>') + 1);

/** Where [tag] leads, as it is written. */
const placeIn = (tag: string) => Array.from(tag.matchAll(PLACE), ([, place]) => place).at(-1);

function numberOf(written: string | undefined): number | null {
  const number = /^[+-]?\d+$/.test(written ?? '') ? Number(written) : Infinity;
  return Math.abs(number) <= LARGEST ? number : null;
}
