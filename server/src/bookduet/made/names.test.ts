import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { bookNameOf, keyOf } from './names';

const { names } = JSON.parse(readFileSync(join(__dirname, '../../../../docs/bookduet/rules/texts.json'), 'utf8')) as {
  names: { voice: string; chapters: [string | null, ...string[]][]; digest: string; title: string; author: string; book: string };
};

it('calls a book as the app does', () => {
  const chapters = names.chapters.map(([title, ...sentences]) => ({ title, sentences }));
  expect(keyOf(names.voice, chapters)).toBe(names.digest);
  expect(bookNameOf(names.title, names.author)).toBe(names.book);
});
