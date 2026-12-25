import { normalizeTitleText } from '../../common/text-match/title-match';
import { genreName, genreOf, genresOf } from './genres';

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
    ['', null],
  ])('%s is %s', (word, genre) => expect(genreOf(word)).toBe(genre));

  it('knows its own names in both languages', () => {
    for (const id of ['fantasy', 'biography', 'children', 'young-adult', 'fiction', 'plays']) {
      expect(genreOf(genreName(id))).toBe(id);
      expect(genreOf(normalizeTitleText(genreName(id, 'ru')))).toBe(id);
    }
  });

  it('keeps each once, the weightiest first', () =>
    expect(genresOf(['Фэнтези', 'Эпическое фэнтези', 'Приключенческое', 'Что-то ещё'])).toEqual(['fantasy', 'adventure']));

  it('names one in the language of the book', () => {
    expect(genreName('classics', 'ru')).toBe('Классика');
    expect(genreName('classics', 'fr')).toBe('Classics');
    expect(genreName('unheard-of')).toBe('unheard-of');
  });
});
