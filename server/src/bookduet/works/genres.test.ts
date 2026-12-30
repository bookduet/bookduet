import { normalizeTitleText } from '../../common/text-match/title-match';
import { forChildren, fromApp, genreName, genreOf, genresIn, genresOf, nameInApp } from './genres';

describe('genres', () => {
  it.each([
    ['Fantasy', 'fantasy'],
    ['Героическое фэнтези', 'fantasy'],
    ['Фантастика', 'science-fiction'],
    ['«Твёрдая» научная фантастика', 'science-fiction'],
    ['Science Fiction & Fantasy', 'science-fiction'],
    ['Классика', 'classics'],
    ['Исторический роман', 'historical'],
    ['Fiction, historical, general', 'historical'],
    ['Historical Fiction', 'historical'],
    ['Детективы', 'crime'],
    ['Russia, History', 'history'],
    ['New York Times bestseller', null],
    ['Убить пересмешника', null],
    ['Бесстрашный', null],
    ['Очень страшные книги', 'horror'],
    ['', null],
  ])('%s is %s', (word, genre) => expect(genreOf(word)).toBe(genre));

  it('knows its own names in both languages', () => {
    for (const id of ['fantasy', 'biography', 'children', 'young-adult', 'fiction', 'plays']) {
      expect(genreOf(genreName(id))).toBe(id);
      expect(genreOf(normalizeTitleText(genreName(id, 'ru')))).toBe(id);
    }
  });

  it.each([
    ['science-fiction', 'Science fiction'],
    ['children', "Children's books"],
    ['fiction', 'Contemporary fiction'],
    ['Cyberpunk', 'Cyberpunk'],
  ])('%s is %s in the app', (id, name) => {
    expect(nameInApp(id)).toBe(name);
    expect(fromApp(name)).toBe(id);
  });

  it('tells books for children from those that others read too', () => {
    expect(forChildren({ genres: ['fantasy', 'children'], pages: null })).toBe(true);
    expect(forChildren({ genres: ['children', 'classics'], pages: 96 })).toBe(false);
    expect(forChildren({ genres: ['fantasy'], pages: 96 })).toBe(false);
  });

  // As Open Library has them, where one school that lent a book is enough for the word.
  it.each<[string, number, string[], boolean]>([
    ['Matilda', 240, ['children', 'fiction', 'fantasy'], true],
    ["Alice's Adventures in Wonderland", 134, ['fantasy', 'children', 'plays', 'adventure', 'fiction'], true],
    ['The Two Towers', 435, ['fantasy', 'fiction', 'adventure', 'science-fiction', 'children'], false],
    ['Pet Sematary', 423, ['fiction', 'history', 'children', 'horror', 'thriller'], false],
    ['Of Mice and Men', 119, ['fiction', 'history', 'romance', 'psychology', 'children'], false],
    ['David Copperfield', 745, ['plays', 'children', 'fiction', 'romance', 'history'], false],
  ])('%s, with %i pages', (_, pages, genres, are) => expect(forChildren({ genres, pages })).toBe(are));

  it('keeps each once, the weightiest first', () =>
    expect(genresOf(['Фэнтези', 'Эпическое фэнтези', 'Приключенческое', 'Что-то ещё'])).toEqual(['fantasy', 'adventure']));

  it('finds them in a sentence', () => {
    expect(genresIn('Clever science fiction, smart and with some humour')).toEqual(['science-fiction', 'humour']);
    expect(genresIn('Исторические романы, фантастику и науку')).toEqual(['historical', 'science-fiction']);
    expect(genresIn('Whatever is good')).toEqual([]);
    expect(genresIn('Сойка-пересмешница')).toEqual([]);
    expect(genresIn('Что-нибудь смешное')).toEqual(['humour']);
  });

  it('names one in the language of the book', () => {
    expect(genreName('classics', 'ru')).toBe('Классика');
    expect(genreName('classics', 'fr')).toBe('Classics');
    expect(genreName('unheard-of')).toBe('unheard-of');
  });
});
