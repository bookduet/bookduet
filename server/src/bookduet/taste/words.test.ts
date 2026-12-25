import { plainWords } from '../works/names';
import { genresSaid, hasTheme, weightOf } from './words';

describe('What a reader wrote about their taste', () => {
  it.each([
    ['Умная проза с юмором, без ужасов.', ['humour'], ['horror']],
    ['I love fantasy and crime but no romance', ['fantasy', 'crime'], ['romance']],
    ["Science fiction. I don't like horror or thrillers", ['science-fiction'], ['horror', 'thriller']],
    ['Не люблю детективы', [], ['crime']],
    ['Something kind and slow', [], []],
    ['', [], []],
  ])('"%s"', (words, likes, never) => {
    const said = genresSaid(words);
    expect(said.likes.sort()).toEqual(likes.sort());
    expect(said.never.sort()).toEqual(never.sort());
  });
});

describe('A theme in a text', () => {
  it.each([
    ['драконы', 'Роман про драконов и людей', true],
    ['magic schools', 'At a school of magic', true],
    ['magic schools', 'At a school of dance', false],
    // Short words only as they are, or "war" would be in "warm".
    ['war', 'A warm summer', false],
    ['war', 'After the war', true],
    ['...', 'Anything', false],
  ])('"%s" in "%s": %s', (theme, text, there) => {
    expect(hasTheme(theme, plainWords(text))).toBe(there);
  });
});

describe('How much a reader liked a book', () => {
  it.each([
    [{ stars: 5 }, 1],
    [{ stars: 2.5, finished: true }, 0],
    [{ stars: 0.5 }, -0.8],
    [{ finished: true }, 0.4],
    [{ stars: null, finished: false }, 0],
    [{}, 0],
  ])('%j', (said, weight) => {
    expect(weightOf(said)).toBeCloseTo(weight, 10);
  });
});
