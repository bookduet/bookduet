import { pauseAfter, placed, readTogether } from './told';

const paragraph = (sentences: string[], at: number, next: string | null = null) => ({ text: sentences[at], paragraph: sentences, at, next });

describe('A sentence where it stands', () => {
  it('has its paragraph around it, and knows what comes after that', () => {
    expect(placed(['Title', 'One.', 'Two.', 'Three.'], [1, 2, 1])).toEqual([
      paragraph(['Title'], 0, 'One.'),
      paragraph(['One.', 'Two.'], 0, 'Three.'),
      paragraph(['One.', 'Two.'], 1, 'Three.'),
      paragraph(['Three.'], 0),
    ]);
  });

  it('is only itself when nobody said where the paragraphs are, or something else than the truth', () => {
    expect(placed(['One.', 'Two.'], null)).toEqual(['One.', 'Two.']);
    expect(placed(['One.', 'Two.'], [1])).toEqual(['One.', 'Two.']);
  });

  it('has no more than a hundred around it', () => {
    const all = placed(
      Array.from({ length: 250 }, (_, at) => `${at}.`),
      [250],
    );
    expect(all[0]).toMatchObject({ at: 0, next: '100.' });
    expect(all[249]).toMatchObject({ text: '249.', at: 49, next: null });
    expect(all.map((one) => (typeof one === 'string' ? 0 : one.paragraph.length))).toContain(50);
  });
});

describe('The pause after a sentence', () => {
  it.each([
    ['in a paragraph', paragraph(['One.', 'Two.'], 0), 300],
    ['before who said it', paragraph(['“Why?”', 'he said.'], 0), 150],
    ['of a paragraph', paragraph(['One.', 'Two.'], 1, 'Three.'), 1050],
    ['of a chapter', paragraph(['One.'], 0), 1050],
    ['between two who speak', paragraph(['“Why?”'], 0, '“Because.”'), 850],
    ['in a poem', paragraph(['Tyger, tyger, burning bright,'], 0, 'In the forests of the night;'), 300],
    ['of a title before a number', paragraph(['Chapter One'], 0, '20 years ago he left.'), 1050],
    ['before a number', paragraph(['He came.', '1905 was a bad year.'], 0), 300],
    ['in the middle of a very long paragraph', paragraph(Array<string>(100).fill('One.'), 99, 'Two.'), 300],
    ['of a paragraph that goes on', paragraph(['He said'], 0, 'and went.'), 300],
  ])('%s', (_, told, pause) => {
    expect(pauseAfter(told, 'en')).toBe(pause);
  });

  it('is longer in a Russian paragraph, and not known of a sentence alone', () => {
    expect(pauseAfter(paragraph(['Раз.', 'Два.'], 0), 'ru')).toBe(500);
    expect(pauseAfter(paragraph(['— Да.'], 0, '— Нет.'), 'ru')).toBe(850);
    expect(pauseAfter('One.', 'en')).toBeNull();
  });
});

describe('What is read in one go', () => {
  it('is as much of a paragraph as the voice takes, and the same for each sentence in it', () => {
    const all = ['a'.repeat(30), 'b'.repeat(30), 'c'.repeat(50), 'd'.repeat(200), 'e'];
    const read = all.map((_, at) => readTogether(paragraph(all, at), 100));
    expect(read.map(({ from, texts }) => [from, texts.length])).toEqual([
      [0, 2],
      [0, 2],
      [2, 1],
      [3, 1],
      [4, 1],
    ]);
  });

  it('is one sentence for a voice that reads one at a time', () => {
    expect(readTogether(paragraph(['One.', 'Two.'], 1), 0)).toEqual({ from: 1, texts: ['Two.'] });
    expect(readTogether('One.', 400)).toEqual({ from: 0, texts: ['One.'] });
  });
});
