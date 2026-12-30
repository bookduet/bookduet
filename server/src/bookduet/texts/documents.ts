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
const OPS = 'http://www.idpf.org/2007/ops';
const XHTML = /<!DOCTYPE\s+html\s+PUBLIC\s+["']-\/\/\w+\/\/DTD XHTML/i;

/**
 * Hears [text], one of the documents a book is made of. What isn't quite XHTML is taken as HTML, as a browser does. A
 * chapter starts at each element whose id is in [starts], which has their titles.
 */
export function hear(chapters: ChapterMaker, text: string, language: string | null, starts: Map<string, string>, isXhtml: boolean): void {
  const page = (isXhtml && xhtmlOf(text)) || new JSDOM(text, { virtualConsole: new VirtualConsole() });
  const awaited = new Map(starts);
  const telling = new Telling(language, (sentence) => chapters.say(sentence));
  const root = page.window.document.documentElement;
  const open = (element: Element) => {
    const title = awaited.get(element.id);
    if (title !== undefined) {
      awaited.delete(element.id);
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
  // Not by calling itself: how deep a file goes is up to the file.
  for (let node: Node | null = root.firstChild; node;) {
    if (node.nodeType === node.TEXT_NODE || node.nodeType === node.CDATA_SECTION_NODE) telling.text(node.nodeValue ?? '');
    const isElement = node.nodeType === node.ELEMENT_NODE;
    if (isElement) open(node as Element);
    if (node.firstChild) {
      node = node.firstChild;
      continue;
    }
    if (isElement) telling.close();
    while (node && !node.nextSibling) {
      node = node.parentNode === root ? null : node.parentNode;
      if (node) telling.close();
    }
    node = node?.nextSibling ?? null;
  }
  telling.flush();
  page.window.close();
}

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
