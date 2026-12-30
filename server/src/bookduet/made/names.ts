import { createHash } from 'node:crypto';

import type { TextChapter } from '../texts/chapters';

// The app names books in the same way: BooksAhead.kt and SavedSentences.kt in `player`. Both have to answer
// docs/bookduet/rules/texts.json, or a book that was added on the website isn't found by the phone.

const digest = (text: string) => createHash('sha256').update(text).digest('hex');

/** This text read by this voice. */
export const keyOf = (voice: string, chapters: TextChapter[]): string =>
  digest([voice, ...chapters.map(({ title, sentences }) => `${title ?? ''}\n${sentences.join('\n')}`)].join('\n\n'));

/** The book, whatever its text: words are corrected in it. */
export const bookNameOf = (title: string, author: string): string => digest(`${title}\n${author}`.toLowerCase());
