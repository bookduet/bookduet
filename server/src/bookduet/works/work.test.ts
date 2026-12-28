import { describe, expect, it } from 'vitest';

import { otherNames, type Work } from './work';

const author = 'J. R. R. Tolkien';
const shown = { title: 'The Hobbit or There and Back Again', author, language: 'en' };

const workWith = (...names: Work['names']): Work => ({ language: 'en', series: {}, names }) as unknown as Work;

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

  it('leaves out translations when nobody says which language the book is in', () => {
    const work = {
      ...workWith({ title: 'Der kleine Hobbit', author, language: 'de' }, { title: 'The Hobbit', author, language: null }),
      language: null,
    };
    expect(otherNames(work, { ...shown, language: null })).toEqual([{ title: 'The Hobbit', author }]);
  });

  it('leaves out the name of its series, which is the book with all volumes', () => {
    const volume = { title: 'The Fellowship of the Ring', author, language: 'en' };
    const work = { ...workWith(volume, { title: 'The Lord of the Rings', author, language: 'en' }), series: { en: 'The Lord of the Rings' } };
    expect(otherNames(work, volume)).toEqual([]);
  });

  it('gives the author in the letters of the title that is shown', () => {
    const work = workWith({ title: 'The Hobbit', author: 'Джон Толкин', language: 'en' });
    expect(otherNames(work, shown)).toEqual([{ title: 'The Hobbit', author }]);
  });

  it('gives no more than a few', () => {
    const work = workWith(...Array.from({ length: 30 }, (_, at) => ({ title: `Title ${at}`, author, language: 'en' })));
    expect(otherNames(work, shown)).toHaveLength(10);
  });
});
