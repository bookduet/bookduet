import { authorKey, authorSound, isbnsOf, languageOf, sameAuthor, sameBook, titleKey, type Recognisable } from './names';

const book = (title: string, author: string, more: Partial<Recognisable> = {}): Recognisable => ({ names: [{ title, author }], ...more });

describe('names', () => {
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

  it.each<[string, Recognisable, Recognisable, string]>([
    ['the same words', book('Белая гвардия', 'Михаил Булгаков'), book('Белая гвардия', 'Булгаков Михаил'), 'sure'],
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
    ['only a surname', book('The White Guard', 'Bulgakov'), book('The White Guard', 'Mikhail Bulgakov'), 'maybe'],
    ['a missing subtitle', book('The Hobbit', 'J. R. R. Tolkien'), book('The Hobbit: There and Back Again', 'Tolkien'), 'maybe'],
    ['a typing error', book('The Guns of Avalom', 'Roger Zelazny'), book('The Guns of Avalon', 'Roger Zelazny'), 'maybe'],
    ['another volume', book('Amber 2', 'Roger Zelazny'), book('Amber 3', 'Roger Zelazny'), 'no'],
    ['another book of the author', book('Dune', 'Frank Herbert'), book('Dune Messiah', 'Frank Herbert'), 'no'],
    ['the same title by another', book('Избранное', 'Михаил Булгаков'), book('Избранное', 'Антон Чехов'), 'no'],
    ['no author', book('Белая гвардия', ''), book('Белая гвардия', 'Михаил Булгаков'), 'maybe'],
    ['a title that is not one', book('', 'Антон Чехов'), book('', 'Антон Чехов'), 'no'],
    ['the same ISBN, long and short', book('Amber', 'Z', { isbns: ['0-380-80906-0'] }), book('Янтарь', 'Ж', { isbns: ['9780380809066'] }), 'sure'],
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
