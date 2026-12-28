import { searchedBy } from '../works/names';
import type { Wanted } from './info-source';

/** What to type into a shop's search: the title and the author of the book as the reader has it. */
export function shopWords(book: Wanted): string {
  const [{ title, author }] = searchedBy(book.names);
  return `${title} ${author}`.trim();
}

/** An address with its question. */
export function link(address: string, question: Record<string, string>): string {
  return `${address}?${new URLSearchParams(question).toString()}`;
}
