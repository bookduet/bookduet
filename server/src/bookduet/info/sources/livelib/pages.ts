import { createHash } from 'node:crypto';

import { plainWords } from '../../../works/names';

/** The same for a title and author, in any order, and for the words in the address of their page. */
export function pageKey(words: string): bigint {
  const same = [...new Set(plainWords(words.replaceAll('-', ' ')))].sort().join(' ');
  return createHash('sha256').update(same).digest().readBigInt64BE();
}

const BOOK = /<loc>https:\/\/www\.livelib\.ru\/book\/(\d+)-([^<]+)<\/loc>/g;
const PART = /<loc>(https:\/\/www\.livelib\.ru\/docs\/books-\d+\.xml(?:\.gz)?)<\/loc>/g;

export const partsIn = (line: string) => [...line.matchAll(PART)].map(([, address]) => address);
export const pagesIn = (line: string) => [...line.matchAll(BOOK)].map(([, id, words]) => ({ key: pageKey(words), id: Number(id) }));
