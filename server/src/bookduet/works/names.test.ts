import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import {
  authorKey,
  authorSound,
  bareTitle,
  isbnsOf,
  languageOf,
  plainTitle,
  sameAuthor,
  sameBook,
  searchedBy,
  soughtWords,
  titleKey,
  type Recognisable,
} from './names';

/** The phone decides by the same rules, and its tests read the same file. */
const rules = JSON.parse(readFileSync(join(__dirname, '../../../../docs/bookduet/rules/names.json'), 'utf8')) as {
  called: { title: string; called: string }[];
  plain: { title: string; series: string | null; plain: string }[];
  searched: { author: string; searched: string }[];
  same: { what: string; books: [string, string][]; answer: string }[];
};
const book = (title: string, author: string, more: Partial<Recognisable> = {}): Recognisable => ({ names: [{ title, author }], ...more });

describe('names', () => {
  it('looks for a word as it was typed only when no other word tells books apart', () => {
    expect(soughtWords('The Wool')).toEqual([{ key: 'vol', typed: 'wool' }]);
    expect(soughtWords('Wool 2')).toEqual([
      { key: 'vol', typed: 'wool' },
      { key: '2', typed: '2' },
    ]);
    expect(soughtWords('Dune')).toEqual([{ key: 'dune' }]);
    expect(soughtWords('Lew Tolstoi')).toEqual([{ key: 'lev' }, { key: 'tolstoi' }]);
    expect(soughtWords('Рой')).toEqual([{ key: 'roi', typed: 'рои' }]);
    // These are written without spaces.
    expect(soughtWords('森林')).toEqual([{ key: '森林' }]);
    expect(soughtWords(' ?! ')).toEqual([]);
  });

  it.each([
    ['The Guns of Avalon', 'guns of Avalon'],
    ['Белая гвардия', 'БЕЛАЯ ГВАРДИЯ'],
    ['Белая гвардия', 'Belaya gvardiya'],
    ['Черный маг', 'Чёрный маг'],
    ['Омон Ра', 'Omon Ra'],
    ['Ампир «В»', 'Ампир В'],
    ['Nine Princes in Amber (Amber, #1)', 'Nine Princes in Amber'],
  ])('%s and %s are one title', (one, other) => expect(titleKey(one)).toBe(titleKey(other)));

  it('keeps a title that is all brackets or only an article', () => {
    expect(titleKey('(Untitled)')).toBe('untitled');
    expect(titleKey('A')).toBe('a');
  });

  it.each(rules.called)('$title is called $called', ({ title, called }) => expect(bareTitle(title)).toBe(called));

  it.each(rules.plain)('$title of $series is $plain', ({ title, series, plain }) => expect(plainTitle(title, series)).toBe(plain));

  it('searches for each name once, without what a shop adds', () => {
    const names = [
      { title: 'The Academy (The Survivors Book Ten)', author: 'Nathan Hystad; Marc Vietor' },
      { title: 'The Academy', author: 'Nathan Hystad' },
      { title: 'Академия', author: 'Нейтан Хистад', language: 'ru' },
      { title: 'A third', author: 'Nathan Hystad' },
    ];
    expect(searchedBy(names)).toEqual([
      { title: 'The Academy', author: 'Nathan Hystad', language: undefined },
      { title: 'Академия', author: 'Нейтан Хистад', language: 'ru' },
    ]);
  });

  it.each(rules.searched)('$author is searched as $searched', ({ author, searched }) =>
    expect(searchedBy([{ title: 'A book', author }])[0].author).toBe(searched),
  );

  it.each([
    ['Михаил Булгаков', 'Bulgakov, Mikhail', 'sure'],
    ['Михаил Афанасьевич Булгаков', 'Mikhail Bulgakov', 'sure'],
    ['Фёдор Достоевский', 'Fedor Dostoyevsky', 'sure'],
    ['Terry Pratchett, Neil Gaiman', 'Terry Pratchett', 'sure'],
    ['Terry Pratchett & Neil Gaiman', 'Pratchett, Terry', 'sure'],
    ['Voltaire', 'Voltaire', 'sure'],
    ['Булгаков', 'Mikhail Bulgakov', 'maybe'],
    ['М. Булгаков', 'Михаил Булгаков', 'maybe'],
    ['', 'Михаил Булгаков', 'maybe'],
    ['Michael Crichton', 'Михаил Булгаков', 'no'],
    ['Аркадий Стругацкий', 'Борис Стругацкий', 'no'],
  ])('%s and %s: %s', (one, other, answer) => expect(sameAuthor(one, other)).toBe(answer));

  it('gives an author one key in any order and script', () => {
    expect(authorKey('Bulgakov, Mikhail')).toBe(authorKey('Михаил Булгаков'));
    expect(authorKey('J. R. R. Tolkien')).toBe('tolken');
  });

  it('hears a misspelt name', () => expect(authorSound('пилевен')).toBe(authorSound('Виктор Пелевин')));

  it.each(rules.same)('$what', ({ books: [one, other], answer }) => {
    expect(sameBook(book(one[0], one[1]), book(other[0], other[1]))).toBe(answer);
    expect(sameBook(book(other[0], other[1]), book(one[0], one[1]))).toBe(answer);
  });

  it.each<[string, Recognisable, Recognisable, string]>([
    [
      'a translation the site knows',
      book('The White Guard', 'Mikhail Bulgakov'),
      {
        names: [
          { title: 'Белая гвардия', author: 'Михаил Булгаков' },
          { title: 'The White Guard', author: '' },
        ],
      },
      'sure',
    ],
    [
      'the same ISBN, long and short, of a translation',
      book('Amber', 'Roger Zelazny', { isbns: ['0-380-80906-0'] }),
      book('Янтарь', 'Роджер Желязны', { isbns: ['9780380809066'] }),
      'sure',
    ],
    ['an ISBN and no author', book('Amber', '', { isbns: ['9780380809066'] }), book('Tales', 'Roger Zelazny', { isbns: ['9780380809066'] }), 'sure'],
    [
      "another author's ISBN",
      book('Dune', 'Frank Herbert', { isbns: ['9780380809066'] }),
      book('Foundation', 'Isaac Asimov', { isbns: ['9780380809066'], authors: ['Isaac Asimov', 'Айзек Азимов'] }),
      'no',
    ],
    [
      "another author's ISBN, in another script",
      book('Dune', 'Frank Herbert', { isbns: ['9780380809066'] }),
      book('Основание', 'Айзек Азимов', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN on two volumes',
      book('Amber 2', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      book('Amber 3', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN on two volumes, one numbered in brackets',
      book('Amber 2', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      book('Amber (Volume 3)', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN, and a series number on one side',
      book('Catch-22 (Catch-22, #1)', 'Joseph Heller', { isbns: ['9780380809066'] }),
      book('Catch-22', 'Joseph Heller', { isbns: ['9780380809066'] }),
      'sure',
    ],
  ])('%s', (_, asked, found, answer) => expect(sameBook(asked, found)).toBe(answer));

  it('keeps only real ISBNs, in their long form', () => expect(isbnsOf(['0380809060', '9780380809066', '123', null])).toEqual(['9780380809066']));

  it.each([
    ['eng', 'en'],
    ['fre', 'fr'],
    ['ru-RU', 'ru'],
    ['English', 'en'],
    ['русский', 'ru'],
    ['Klingon', null],
    ['', null],
    [null, null],
  ])('the language %s is %s', (given, code) => expect(languageOf(given)).toBe(code));
});
