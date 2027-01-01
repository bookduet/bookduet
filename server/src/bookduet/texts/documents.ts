import { JSDOM, VirtualConsole } from 'jsdom';

import type { ChapterMaker } from './chapters';
import { Telling } from './telling';
import { withoutNames } from './xml';

const SILENT = new Set(['head', 'script', 'style', 'svg', 'math', 'audio', 'video', 'template', 'rt', 'rp', 'object', 'iframe']);
const SILENT_TYPES = new Set(['noteref', 'footnote', 'footnotes', 'endnote', 'endnotes', 'rearnote', 'rearnotes', 'pagebreak', 'toc']);
const BLOCKS = new Set(
  (
    'address article aside blockquote body br caption dd details dialog div dl dt fieldset figcaption figure footer form h1 h2 h3 h4 h5 h6 ' +
    'header hgroup hr li main nav ol p pre section table tbody td tfoot th thead tr ul'
  ).split(' '),
);
/** Where words are parted besides. */
const APART = new Set([...BLOCKS, 'center', 'dir', 'menu', 'object', 'svg', 'img']);
const OPS = 'http://www.idpf.org/2007/ops';
const XHTML = /<!DOCTYPE\s+html\s+PUBLIC\s+["']-\/\/\w+\/\/DTD XHTML/i;

const LONGEST_HEADING = 100;

/** Titles of chapters by an attribute and its value: each chapter starts at the element that has it. */
export type Starts = ReadonlyMap<string, ReadonlyMap<string, string>>;

/**
 * Hears [text], one of the documents a book is made of. What isn't quite XHTML is taken as HTML, as a browser does.
 */
export function hear(chapters: ChapterMaker, text: string, language: string | null, starts: Starts, isXhtml: boolean): void {
  const page = (isXhtml && xhtmlOf(text)) || htmlOf(text);
  const awaited = Array.from(starts, ([attribute, titles]) => ({ attribute, titles: new Map(titles) }));
  const titleAt = (element: Element) => {
    for (const { attribute, titles } of awaited) {
      const value = element.getAttribute(attribute);
      const title = value === null ? undefined : titles.get(value);
      if (value === null || title === undefined) continue;
      titles.delete(value);
      return title;
    }
    return undefined;
  };
  const telling = new Telling(language, (paragraph) => chapters.say(paragraph));
  const root = page.window.document.documentElement;
  const open = (element: Element) => {
    const title = titleAt(element);
    if (title !== undefined) {
      telling.flush();
      chapters.start(title);
    }
    const types = (element.getAttributeNS(OPS, 'type') ?? element.getAttribute('epub:type') ?? '').split(' ');
    const name = element.localName;
    telling.open({
      silent: SILENT.has(name) || element.hasAttribute('hidden') || types.some((type) => SILENT_TYPES.has(type)),
      block: BLOCKS.has(name),
      isLink: name === 'a',
    });
  };
  visit(root, { text: (text) => telling.text(text), open, close: () => telling.close() });
  telling.flush();
  page.window.close();
}

/** A list of chapters is for the eye, but it may be in one document with the whole book. */
export function isOfLinks(text: string): boolean {
  const { document } = htmlOf(text).window;
  const links = [...document.querySelectorAll('a')].reduce((all, link) => all + wordsOf(link).length, 0);
  return wordsOf(document.documentElement).length - links < Math.max(links, LONGEST_HEADING);
}

export const elementsOf = (text: string, which: string): Element[] => [...htmlOf(text).window.document.querySelectorAll(which)];

/** What is written in [element], as the app has it: jsoup's `text()`. Lines and blocks are parted by one space. */
export function wordsOf(element: Element): string {
  let words = '';
  const apart = ({ localName }: Element) => {
    if (APART.has(localName)) words += ' ';
  };
  const text = (text: string, { localName }: Element) => {
    if (localName !== 'script' && localName !== 'style') words += text;
  };
  visit(element, { text, open: apart, close: apart });
  return words
    .replace(/[\u200B\u00AD]/g, '')
    .replace(/[ \t\n\f\r\u00A0]+/g, ' ')
    .trim();
}

interface Visitor {
  text: (text: string, inside: Element) => void;
  open: (element: Element) => void;
  close: (element: Element) => void;
}

/** Goes through all that is in [root], in the order of the file. Not by calling itself: how deep a file goes is up to the file. */
function visit(root: Element, { text, open, close }: Visitor): void {
  let inside = root;
  for (let node: Node | null = root.firstChild; node;) {
    if (node.nodeType === node.TEXT_NODE || node.nodeType === node.CDATA_SECTION_NODE) text(node.nodeValue ?? '', inside);
    if (node.nodeType === node.ELEMENT_NODE) {
      open(node as Element);
      if (node.firstChild) {
        inside = node as Element;
        node = node.firstChild;
        continue;
      }
      close(node as Element);
    }
    while (!node.nextSibling && inside !== root) {
      close(inside);
      node = inside;
      inside = inside.parentElement!;
    }
    node = node.nextSibling;
  }
}

const htmlOf = (text: string) => new JSDOM(text, { virtualConsole: new VirtualConsole() });

function xhtmlOf(text: string): JSDOM | null {
  try {
    const page = new JSDOM(XHTML.test(text) ? withoutNames(text) : text, {
      contentType: 'application/xhtml+xml',
      virtualConsole: new VirtualConsole(),
    });
    // Without a namespace the page takes it as HTML.
    return page.window.document.documentElement?.namespaceURI ? page : null;
  } catch {
    return null;
  }
}
