import { plainWords } from '../works/names';
import { genresSaid, hasTheme, weightOf } from './words';

describe('What a reader wrote about their taste', () => {
  it.each([
    ['Умная проза с юмором, без ужасов.', ['humour'], ['horror']],
    ['I love fantasy and crime but no romance', ['fantasy', 'crime'], ['romance']],
    ["Science fiction. I don't like horror or thrillers", ['science-fiction'], ['horror', 'thriller']],
    ['Не люблю детективы', [], ['crime']],
    ['Fantasy, not horror', ['fantasy'], ['horror']],
    ['Фэнтези, но не ужасы', ['fantasy'], ['horror']],
    ["I don't enjoy horror", [], ['horror']],
    ['Can’t stand romance', [], ['romance']],
    ['I cannot stand romance and avoid horror', [], ['romance', 'horror']],
    ['Не читаю детективы', [], ['crime']],
    ['I hate romance and love fantasy', ['fantasy'], ['romance']],
    ['Не люблю ужасы и люблю фэнтези', ['fantasy'], ['horror']],
    ['No horror and no romance', [], ['horror', 'romance']],
    ['Не люблю ужасы и не читаю детективы', [], ['horror', 'crime']],
    // A "not" that refuses nothing.
    ['Not only fantasy but also crime', ['fantasy', 'crime'], []],
    ['Не только фэнтези, но и детективы', ['fantasy', 'crime'], []],
    ["I don't mind horror and can't get enough of fantasy", ['fantasy', 'horror'], []],
    ['Something kind and slow', [], []],
    ['something funny', ['humour'], []],
    ['что-нибудь смешное, но не страшное', ['humour'], ['horror']],
    ['a scary love story', ['horror', 'romance'], []],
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
