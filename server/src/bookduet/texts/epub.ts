import iconv from 'iconv-lite';

import { type BookText, ChapterMaker } from './chapters';
import { hear } from './documents';
import { NoWords } from './no-words';
import { languageOf } from './sentences';
import { elementsIn, nameOf, withoutNames, wordsIn, xmlOf, type XmlNode } from './xml';

const HEAD_BYTES = 200;
const ENCODING = /^\W*<\?xml[^>]*encoding=["']([\w.-]+)["']/;
const NCX = 'application/x-dtbncx+xml';

/** The file at a path in the book, or null when there is none. */
export type Files = (path: string) => Promise<Buffer | null>;

interface Item {
  path: string;
  type?: string;
  isContents: boolean;
}

/** A chapter starts at the element [id] of a file, or where the file does. */
interface Entry {
  path: string;
  id: string | null;
  title: string;
}

/** Reads the text of an EPUB as the app does, chapter by chapter as its contents name them: Epub.kt in `player`. */
export async function readEpub(files: Files, told: string | null): Promise<BookText> {
  const chapters = new ChapterMaker();
  const container = await xmlAt(files, 'META-INF/container.xml');
  const opf = container && [...elementsIn(container)].find((one) => nameOf(one) === 'rootfile')?.attribs?.['full-path'];
  const book = opf ? await xmlAt(files, opf) : null;
  if (!opf || !book) throw new NoWords('damaged', { cause: new Error('The book has no package') });

  const items = new Map<string, Item>();
  const spine: { id: string; isText: boolean }[] = [];
  let language = told;
  for (const one of elementsIn(book)) {
    const { id = '', href = '', idref = '', linear, properties = '', 'media-type': type } = one.attribs ?? {};
    if (nameOf(one) === 'language') language ??= languageOf(wordsIn(one));
    if (nameOf(one) === 'item') items.set(id, { path: pathOf(opf, href).path, type, isContents: properties.split(' ').includes('nav') });
    if (nameOf(one) === 'itemref') spine.push({ id: idref, isText: linear !== 'no' });
  }
  const all = [...items.values()];
  const contents = all.find((item) => item.isContents) ?? all.find((item) => item.type === NCX);
  const entries = contents ? await contentsOf(files, contents) : [];
  let found = 0;
  for (const { id, isText } of spine) {
    const item = items.get(id);
    const text = item && isText && !item.isContents ? await textAt(files, item.path) : null;
    if (!item || text === null) continue;
    found++;
    const here = entries.filter(({ path }) => path === item.path);
    const whole = here.find((entry) => entry.id === null);
    if (whole) chapters.start(whole.title);
    // The last one with the same id counts.
    const starts = new Map(here.flatMap((entry) => (entry.id === null ? [] : [[entry.id, entry.title]])));
    hear(chapters, text, language, new Map([['id', starts]]), item.type !== 'text/html');
  }
  if (!found) throw new NoWords('damaged', { cause: new Error('None of the documents is there') });
  return { language, chapters: chapters.all() };
}

async function contentsOf(files: Files, from: Item): Promise<Entry[]> {
  const entries: Entry[] = [];
  const add = (href: string | undefined, title: string) => {
    const name = title.replace(/\s+/g, ' ').trim();
    if (href !== undefined && name) entries.push({ ...pathOf(from.path, href), title: name });
  };
  const xml = await xmlAt(files, from.path);
  if (!xml) return entries;
  if (!from.isContents) {
    // An NCX says the title first, then where it is.
    let called = '';
    for (const one of elementsIn(xml)) {
      if (nameOf(one) === 'text') called = wordsIn(one);
      if (nameOf(one) === 'content') add(one.attribs?.src, called);
    }
    return entries;
  }
  const isOther = (one: XmlNode) => nameOf(one) === 'nav' && ![undefined, 'toc'].includes(one.attribs?.['epub:type']);
  for (const one of elementsIn(xml, isOther)) if (nameOf(one) === 'a') add(one.attribs?.href, wordsIn(one));
  return entries;
}

async function xmlAt(files: Files, path: string): Promise<XmlNode | null> {
  const text = await textAt(files, path);
  return text === null ? null : xmlOf(withoutNames(text));
}

async function textAt(files: Files, path: string): Promise<string | null> {
  const bytes = await files(path);
  if (!bytes) return null;
  const declared = ENCODING.exec(bytes.subarray(0, HEAD_BYTES).toString('latin1'))?.[1];
  return iconv.decode(bytes, declared && iconv.encodingExists(declared) ? declared : 'utf8');
}

/** The path in the archive that [href], written in the file [from], leads to, and the element there. */
function pathOf(from: string, href: string): { path: string; id: string | null } {
  const [path] = href.split('#', 1);
  const id = href.slice(path.length + 1) || null;
  if (!path) return { path: from, id };
  const steps = from.split('/').slice(0, -1);
  for (const step of decoded(path).split('/')) {
    if (step === '..') steps.pop();
    else if (step && step !== '.') steps.push(step);
  }
  return { path: steps.join('/'), id };
}

/** A name with a "%" that means nothing is a name as it is. */
function decoded(path: string): string {
  try {
    return decodeURIComponent(path);
  } catch {
    return path;
  }
}
