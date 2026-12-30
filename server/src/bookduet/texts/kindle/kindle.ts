import type { FileHandle } from 'node:fs/promises';
import { setImmediate } from 'node:timers/promises';

import { type BookText, ChapterMaker } from '../chapters';
import { hear, type Starts } from '../documents';
import { languageOf } from '../sentences';
import { KindleFile } from './kindle-file';
import { newParts } from './new-parts';
import { oldParts } from './old-parts';

/** One of the documents that the app's page makes of a book, with the chapters that start in it. */
export interface Part {
  text: string;
  /** A list of the chapters, or nothing at all: it isn't read. */
  isSkipped: boolean;
  starts: Starts;
  /** Of a chapter that starts where the document does. */
  title?: string;
}

/**
 * Reads the text of an AZW3 or MOBI as the app does: `kindle` in `player`. Throws [NoWords] for one that is locked, and
 * other errors for one that is damaged.
 */
export async function readKindle(file: FileHandle, told: string | null): Promise<BookText> {
  const book = await KindleFile.of(file);
  const language = told ?? languageOf(book.language);
  const chapters = new ChapterMaker();
  for (const { text, isSkipped, starts, title } of book.isNew ? await newParts(book) : await oldParts(book)) {
    if (isSkipped) continue;
    // Pages that were heard are only freed in a pause, and a thick book has thousands.
    await setImmediate();
    if (title !== undefined) chapters.start(title);
    hear(chapters, text, language, starts, book.isNew);
  }
  return { language, chapters: chapters.all() };
}
