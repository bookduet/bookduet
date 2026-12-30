import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { authorOf, dayFirstIn, dayOf, isbnOf, numberInSeries, starsOf, titleAndSeries } from './files/cells';
import { looksForChildren } from './files/children';
import { sameOf } from './same';

/** The phone decides by the same rules, and its tests read the same file. */
const rules = JSON.parse(readFileSync(join(__dirname, '../../../../docs/bookduet/rules/history.json'), 'utf8')) as {
  days: { text: string; monthFirst?: boolean; day: string | null }[];
  stars: { text: string; outOf: number; stars: number | null }[];
  isbns: { text: string; isbn: string | null }[];
  titles: { text: string; title: string; series: string | null; number: number | null }[];
  authors: { text: string; lastFirst?: boolean; author: string }[];
  same: { title: string; author: string; same: string }[];
  children: { author: string; kinds: string[]; isForChildren: boolean }[];
};

describe('What is in the cells of a history', () => {
  it.each(rules.days)('the day in "$text" is $day', ({ text, monthFirst, day }) => expect(dayOf(text, !monthFirst)).toBe(day));

  it('knows the order of all days from a clear one', () => {
    expect(dayFirstIn('25/12/2024')).toBe(true);
    expect(dayFirstIn('12/25/2024')).toBe(false);
    for (const day of ['', '03/05/2025', '2024-12-25']) expect(dayFirstIn(day)).toBeNull();
  });

  it.each(rules.stars)('"$text" out of $outOf is $stars', ({ text, outOf, stars }) => expect(starsOf(text, outOf)).toBe(stars));

  it.each(rules.isbns)('the ISBN in "$text" is $isbn', ({ text, isbn }) => expect(isbnOf(text)).toBe(isbn));

  it.each(rules.titles)('"$text" is $title', ({ text, title, series, number }) => {
    expect(titleAndSeries(text)).toEqual({ title, series });
    expect(numberInSeries(text)).toBe(number);
  });

  it.each(rules.authors)('"$text" is by $author', ({ text, lastFirst, author }) => expect(authorOf(text, lastFirst)).toBe(author));

  it.each(rules.same)('$title by $author is known by one name', ({ title, author, same }) => expect(sameOf(title, author)).toBe(same));

  it.each(rules.children)('tells whether $kinds by "$author" is for children', ({ author, kinds, isForChildren }) =>
    expect(looksForChildren(author, kinds)).toBe(isForChildren),
  );

  it('cuts what is longer than any real one', () => {
    const long = 'x'.repeat(19_000);
    expect(titleAndSeries(long).title).toHaveLength(500);
    expect(authorOf(long)).toHaveLength(500);
  });

  it('takes no time for a title of spaces and brackets', () => {
    const startedAt = performance.now();
    for (const part of [' ', '(', '( ', '(a #', '[a ', '( Edition']) {
      const title = `A${part.repeat(19_000 / part.length)}`;
      for (let time = 0; time < 100; time++) titleAndSeries(title);
    }
    expect(performance.now() - startedAt).toBeLessThan(6_000);
  });
});
