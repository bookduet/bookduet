import { titleKey, type Name, type Recognisable } from './names';

/** What a site tells about a book, apart from its ratings. The first of [names] is the book's own title and author. */
export interface Told extends Recognisable {
  /** What the site calls it. */
  id: string;
  /** The language it was written in. */
  language?: string | null;
  /** The languages it can be read in. */
  languages?: string[];
  year?: number | null;
  series?: { name: string; /** The same in the language of the book. */ original?: string; number?: number | null } | null;
  /** In the site's own words, the weightiest first. */
  genres?: string[];
  text?: { language: string; text: string } | null;
  pages?: number | null;
  cover?: string | null;
  audio?: boolean;
  minutes?: number | null;
}

export interface Work {
  id: number;
  known: boolean;
  title: string;
  author: string;
  authorId: number | null;
  language: string | null;
  languages: string[];
  year: number | null;
  /** By language. */
  series: Record<string, string>;
  seriesKeys: string[];
  number: number | null;
  genres: string[];
  texts: Record<string, string>;
  pages: number | null;
  cover: string | null;
  audio: boolean;
  minutes: number | null;
  alike: number[] | null;
  names: Name[];
  isbns: string[];
  /** What each site calls it. */
  ids: { source: string; id: string }[];
}

export interface Author {
  id: number;
  name: string;
  books: number;
}

export const keyOf = (id: number) => `w${id}`;

export function idOf(key: string | null | undefined): number | null {
  const id = /^w(\d{1,9})$/.exec(key ?? '')?.[1];
  return id ? Number(id) : null;
}

/** The name of its series beside a title in this language. */
export function seriesOf(work: Work, language: string | null | undefined): string | undefined {
  return work.series[language ?? ''] ?? work.series[work.language ?? ''] ?? Object.values(work.series)[0];
}

/** The title and author to show a reader of these languages: the book's own when they read it, else a translation. */
export function shownName(work: Work, languages: readonly string[]): Name {
  const own = { title: work.title, author: work.author, language: work.language };
  if (languages.length === 0 || !work.language || languages.includes(work.language)) return own;
  for (const language of languages) {
    const name = work.names.find((each) => each.language === language);
    if (name) return { ...name, author: name.author || work.author };
  }
  return own;
}

const MOST_OTHER_NAMES = 10;
const isCyrillic = (name: string) => /\p{Script=Cyrillic}/u.test(name);

/**
 * What else a book with this name is called in the same language: "The Hobbit" beside "The Hobbit or There and Back
 * Again". A translation isn't among them, as a reader may have only the one or want the other too. Nor is the name of
 * its series, which can be another book: all volumes in one.
 */
export function otherNames(work: Work, shown: Name): Pick<Name, 'title' | 'author'>[] {
  const own = titleKey(shown.title);
  const language = shown.language ?? work.language ?? work.names.find((name) => name.language && titleKey(name.title) === own)?.language;
  const seen = new Set([own, ...Object.values(work.series).map(titleKey)]);
  const others = work.names.filter((name) => {
    const key = titleKey(name.title);
    const isSame = (!name.language || name.language === language) && isCyrillic(name.title) === isCyrillic(shown.title);
    if (!key || !isSame || seen.has(key)) return false;
    seen.add(key);
    return true;
  });
  // Some sites give the author in their own letters with every title.
  const authorOf = ({ author }: Name) => (author && isCyrillic(author) === isCyrillic(shown.author) ? author : shown.author);
  return others.slice(0, MOST_OTHER_NAMES).map((name) => ({ title: name.title, author: authorOf(name) }));
}
