import { normalizeTitleText } from '../../common/text-match/title-match';
import { forChildren, genreName, genreOf, genresIn, genresOf } from './genres';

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

  it('tells books for children from those that others read too', () => {
    expect(forChildren(['fantasy', 'children'])).toBe(true);
    expect(forChildren(['children', 'classics'])).toBe(false);
    expect(forChildren(['fantasy'])).toBe(false);
  });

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
