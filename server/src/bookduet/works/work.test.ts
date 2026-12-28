import { describe, expect, it } from 'vitest';

import { otherNames, type Work } from './work';

const author = 'J. R. R. Tolkien';
const shown = { title: 'The Hobbit or There and Back Again', author, language: 'en' };

const workWith = (...names: Work['names']): Work => ({ language: 'en', names }) as Work;

describe('otherNames', () => {
  it('gives what else a book is called in the same language', () => {
    const work = workWith(
      shown,
      { title: 'The Hobbit', author: '', language: 'en' },
      { title: 'The  hobbit!', author, language: null },
      { title: 'Hobbit, the first book', author, language: null },
    );
    expect(otherNames(work, shown)).toEqual([
      { title: 'The Hobbit', author },
      { title: 'Hobbit, the first book', author },
    ]);
  });

  it('leaves out translations, also those of an unknown language in other letters', () => {
    const work = workWith(
      { title: 'Le Hobbit ou Un aller et retour', author, language: 'fr' },
      { title: 'Хоббит, или Туда и обратно', author: 'Джон Толкин', language: null },
    );
    expect(otherNames(work, shown)).toEqual([]);
  });

  it('gives no more than a few', () => {
    const work = workWith(...Array.from({ length: 30 }, (_, at) => ({ title: `Title ${at}`, author, language: 'en' })));
    expect(otherNames(work, shown)).toHaveLength(10);
  });
});
