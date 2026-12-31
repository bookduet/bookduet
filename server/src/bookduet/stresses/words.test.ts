import { doubtsIn, ruled, words, wordsIn, writtenLike } from './words';

const A = '\u0301';
const found = (sentence: string) => doubtsIn(sentence).map(({ at, word }) => [at, word]);

describe('The words with two readings', () => {
  it('have two that are written as the word is, each with a meaning', () => {
    expect(words().size).toBeGreaterThan(700);
    for (const [word, readings] of words()) {
      expect(readings[0].said).not.toBe(readings[1].said);
      for (const { said, means } of readings) {
        expect(said.replaceAll(A, '').replaceAll('ё', 'е'), word).toBe(word);
        expect(said, word).toMatch(/ё|[аеиоуыэюя]\u0301/);
        expect(means, word).toMatch(/^[«а-яё]/i);
      }
    }
  });

  it('share the meanings that many have', () => {
    const table = '# of whom\n@one\tодна\nруки\tруки́\t@one: нет руки\tру́ки\tих две\n';
    expect(wordsIn(table).get('руки')).toEqual([
      { said: `руки${A}`, means: 'одна: нет руки', number: 'one' },
      { said: `ру${A}ки`, means: 'их две' },
    ]);
    expect(() => wordsIn('руки\tруки́\t@none\tру́ки\tих две')).toThrow('@none');
  });

  it('are found where they stand alone, with neither a stress nor "ё"', () => {
    expect(found('Все руки, и ВСЕ!')).toEqual([
      [0, 'Все'],
      [4, 'руки'],
      [12, 'ВСЕ'],
    ]);
    expect(found(`все${A} всё все-таки кое-все рукиx`)).toEqual([]);
  });
});

describe('The word before', () => {
  const said = (sentence: string) => doubtsIn(sentence).map((doubt) => ruled(sentence, doubt));

  it.each([
    ['Ни слова больше', `сло${A}ва`],
    ['две руки', `руки${A}`],
    ['Из-за стены', `стены${A}`],
    ['взял в руки', `ру${A}ки`],
    ['поехал в города', `города${A}`],
    ['вышел из дома', `до${A}ма`],
    ['для начала', `нача${A}ла`],
  ])('settles how many there are: %s', (sentence, reading) => {
    expect(said(sentence)).toEqual([reading]);
  });

  it.each(['мои руки', 'руки', 'Из-за, руки', 'из замка', 'в начала', 'смотрел на директора', 'через года два'])(
    'settles nothing else: %s',
    (sentence) => {
      expect(said(sentence)).toEqual([null]);
    },
  );
});

it('keeps the capitals of the book', () => {
  expect(writtenLike('Все', 'всё')).toBe('Всё');
  expect(writtenLike('ВСЕ', `все${A}`)).toBe(`ВСЕ${A}`);
  expect(writtenLike('Руки', `ру${A}ки`)).toBe(`Ру${A}ки`);
  expect(writtenLike('Окна', `о${A}кна`)).toBe(`О${A}кна`);
});
