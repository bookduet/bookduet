import { type BookText, ChapterMaker } from './chapters';
import { languageOf } from './sentences';
import { Telling } from './telling';
import { elementsIn, isElement, wordsIn, xmlOf, type XmlNode } from './xml';

const PICTURE_ENDS = '</binary>';
const PARAGRAPH_ENDS = /<\/(?:p|v|subtitle|text-author|date|th|td)>/g;

/** How the reader's page shows an element of an FB2 (foliate's fb2.js): what it knows in it, and nothing else. */
interface Shown {
  block: boolean;
  special?: 'picture' | 'stanza' | 'title';
  inside: () => Record<string, Shown>;
}

const shown = (inside: () => Record<string, Shown> = () => ({}), special?: Shown['special']): Shown => ({ block: true, special, inside });
const picture: Shown = shown(undefined, 'picture');

const WORDS: Record<string, Shown> = {
  ...Object.fromEntries(
    ['strong', 'emphasis', 'style', 'a', 'strikethrough', 'sub', 'sup', 'code'].map((name) => [name, { block: false, inside: () => WORDS }]),
  ),
  image: { ...picture, block: false },
};
const PARAGRAPH = shown(() => WORDS);
const LINES = { p: PARAGRAPH, 'empty-line': shown() };
const TABLE = { tr: shown(() => ({ th: PARAGRAPH, td: PARAGRAPH })) };
const TITLE = shown(() => LINES, 'title');
const WHOLE = shown(() => SECTION);
const POEM = {
  epigraph: WHOLE,
  subtitle: PARAGRAPH,
  'text-author': PARAGRAPH,
  date: PARAGRAPH,
  stanza: shown(() => ({ title: shown(() => LINES), subtitle: PARAGRAPH }), 'stanza'),
};
const SECTION: Record<string, Shown> = {
  title: TITLE,
  epigraph: WHOLE,
  image: picture,
  annotation: shown(),
  section: WHOLE,
  p: PARAGRAPH,
  poem: shown(() => POEM),
  subtitle: PARAGRAPH,
  cite: WHOLE,
  'empty-line': shown(),
  table: shown(() => TABLE),
  'text-author': PARAGRAPH,
};
const BODY: Record<string, Shown> = { image: picture, title: TITLE, epigraph: WHOLE, section: WHOLE };

const known = (names: Record<string, Shown>, node: XmlNode): Shown | undefined =>
  node.name && Object.hasOwn(names, node.name) ? names[node.name] : undefined;

/** Its pictures are most of a file. */
function withoutPictures(text: string): string {
  const kept: string[] = [];
  const start = /<binary[\s>]/g;
  let from = 0;
  for (let found = start.exec(text); found; found = start.exec(text)) {
    const end = text.indexOf(PICTURE_ENDS, found.index);
    if (end < 0) break;
    kept.push(text.slice(from, found.index));
    from = start.lastIndex = end + PICTURE_ENDS.length;
  }
  return kept.join('') + text.slice(from);
}

/** Of a file that was cut short the app doesn't say the paragraph where it ends. A cut in a poem or a title it takes otherwise. */
function whole(text: string): string {
  if (text.includes('</FictionBook')) return text;
  const last = [...text.matchAll(PARAGRAPH_ENDS)].at(-1);
  return last ? text.slice(0, last.index + last[0].length) : text;
}

/** Reads the text of an FB2 as the app does: Fb2.kt in `player`. */
export function readFb2(text: string, told: string | null): BookText {
  const book = xmlOf(whole(withoutPictures(text)));
  let language = told;
  const bodies: XmlNode[] = [];
  for (const node of elementsIn(book, ({ name }) => name === 'body')) {
    if (node.name === 'lang') language ??= languageOf(wordsIn(node));
    if (node.name === 'body') bodies.push(node);
  }
  const chapters = new ChapterMaker();
  // The first body is the book. Others are notes, unless they have no name.
  for (const [index, body] of bodies.entries()) if (index === 0 || body.attribs?.name === undefined) readBody(body, chapters, language);
  return { language, chapters: chapters.all() };
}

function readBody(body: XmlNode, chapters: ChapterMaker, language: string | null): void {
  for (const node of body.children ?? []) {
    const how = known(BODY, node);
    if (how) tell(node, how, chapters, new Telling(language, (paragraph) => chapters.say(paragraph)));
  }
}

function tell(node: XmlNode, how: Shown, chapters: ChapterMaker, telling: Telling): void {
  if (how.special === 'title') chapters.headingStarts();
  const isLink = node.name === 'a';
  telling.open({ silent: isLink && node.attribs?.type === 'note', block: how.block, isLink });
  if (how.special !== 'picture') tellInside(node, how, chapters, telling);
  telling.close();
  if (how.special === 'title') chapters.headingEnds();
}

function tellInside(node: XmlNode, how: Shown, chapters: ChapterMaker, telling: Telling): void {
  /** The page puts the lines of a stanza at its end, each as a paragraph. */
  const lines: string[] = [];
  for (const child of node.children ?? []) {
    const one = known(how.inside(), child);
    if (one) tell(child, one, chapters, telling);
    else if (!isElement(child)) telling.text(wordsIn(child));
    else if (how.special === 'stanza' && child.name === 'v') lines.push(wordsIn(child));
  }
  for (const line of lines) {
    telling.text(line);
    telling.flush();
  }
}
