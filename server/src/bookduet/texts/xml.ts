import { load } from 'cheerio';

/** An element or a text, as cheerio has them. */
export interface XmlNode {
  type: string;
  name?: string;
  attribs?: Record<string, string>;
  data?: string;
  children?: XmlNode[];
}

/** Reads what can be read of it: a damaged end does no harm. */
export function xmlOf(text: string): XmlNode {
  return load(text, { xml: { xmlMode: true, decodeEntities: true } }).root()[0] as unknown as XmlNode;
}

export const isElement = (node: XmlNode): boolean => node.attribs !== undefined;

/** Without the prefix of its namespace. */
export const nameOf = (node: XmlNode): string => node.name?.split(':').at(-1) ?? '';

/** All elements in [node], in the order of the file. Not into those that [passes] says. */
export function* elementsIn(node: XmlNode, passes: (node: XmlNode) => boolean = () => false): Generator<XmlNode> {
  const waiting = [...(node.children ?? [])].reverse();
  for (let next = waiting.pop(); next; next = waiting.pop()) {
    if (isElement(next)) {
      yield next;
      if (passes(next)) continue;
    }
    waiting.push(...[...(next.children ?? [])].reverse());
  }
}

export function wordsIn(node: XmlNode): string {
  if (node.type === 'text') return node.data ?? '';
  return (node.children ?? []).map(wordsIn).join('');
}

/** What [text] says in letters: "&amp;" and "&#38;" are "&". Its tags stay. */
export const withoutEscapes = (text: string): string => text.replace(/&#?\w+;?/g, (escape) => load(escape, null, false).text());

const NAMED = /&\w+;/g;
const OF_XML = new Set(['&amp;', '&lt;', '&gt;', '&quot;', '&apos;']);

/** XML knows only five names of letters. Books use those of HTML, such as "&rsquo;". */
export function withoutNames(text: string): string {
  const letters = new Map<string, string>();
  return text.replace(NAMED, (name) => {
    if (OF_XML.has(name)) return name;
    const letter = letters.get(name) ?? load(name, null, false).text();
    letters.set(name, letter);
    return letter;
  });
}
