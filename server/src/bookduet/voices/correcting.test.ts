import { correcting, having, readingsOf } from './correcting';
import { russianPieces } from './russian';

const A = '\u0301';
const said = (text: string) => russianPieces(text).map((piece) => piece.text);

describe('A corrected word', () => {
  const correct = correcting([
    { word: 'Белеве', said: 'Белёве' },
    { word: 'воды', said: `во${A}ды` },
    { word: 'Анна Сергеевна', said: `А${A}нна Сергевна` },
    { word: 'Анна', said: `Анна${A}` },
    { word: 'C.S.', said: 'see ess' },
  ]);

  it.each([
    ['где-нибудь в Белеве или Жиздре', 'где-нибудь в Белёве или Жиздре'],
    ['В БЕЛЕВЕ. Белеве!', 'В Белёве. Белёве!'],
    ['то воды с сиропом, то водыч и подводы', `то во${A}ды с сиропом, то водыч и подводы`],
    ['Анна  Сергеевна и Анна', `А${A}нна Сергевна и Анна${A}`],
    ['by C.S. Lewis, not CxSx', 'by See ess Lewis, not CxSx'],
    ['«Да!» Воды не было.', `«Да!» Во${A}ды не было.`],
    ['«Да!» белеве', '«Да!» белёве'],
    ['ничего такого', 'ничего такого'],
  ])('is said otherwise wherever it stands alone: %s', (written, spoken) => {
    expect(correct(written)).toBe(spoken);
  });

  it('is found in however the file writes its letters', () => {
    expect(correcting([{ word: 'йод', said: 'ёд' }])('и\u0306од')).toBe('ёд');
  });

  it('is not what stands before an apostrophe, unless it owns something', () => {
    const don = correcting([{ word: 'Don', said: 'Dohn' }]);
    expect(don("Don, I don't. Don’t! Don's and Don’s 'Don' house")).toBe("Dohn, I don't. Don’t! Dohn's and Dohn’s 'Dohn' house");
    expect(having('Don')("I don't")).toBe(false);
  });

  it('is found with either apostrophe', () => {
    const correct = correcting([{ word: "D'Artagnan", said: 'Dartanyan' }]);
    expect(correct("D'Artagnan, D’Artagnan")).toBe('Dartanyan, Dartanyan');
    expect(having('D’Artagnan')("D'Artagnan")).toBe(true);
  });

  it('never makes a sentence grow beyond all reason', () => {
    const text = 'а, '.repeat(300);
    expect(correcting([{ word: 'а', said: 'а, '.repeat(60) }])(text)).toBe(text);
  });

  it('is looked for as it is replaced', () => {
    const has = having('Белеве');
    expect(['В БЕЛЕВЕ.', 'Белевец', 'Белеве', 'в Белев'].map(has)).toEqual([true, false, true, false]);
  });

  it('goes before a stress that is known, and leaves the others', () => {
    const stresses = [
      { at: 0, word: 'Воды', said: `Воды${A}` },
      { at: 5, word: 'замка', said: `за${A}мка` },
      { at: 12, word: 'все', said: 'всё' },
    ];
    expect(correct('Воды замка: все.', stresses)).toBe(`Во${A}ды за${A}мка: всё.`);
    expect(correcting([])('Воды замка: все.', stresses)).toBe(`Воды${A} за${A}мка: всё.`);
    expect(said(correcting([])('Воды замка: все.', stresses))).toEqual(['Вод+ы з+амка: всё']);
  });

  it('leaves everything as it is when there is none', () => {
    expect(correct('и\u0306од')).toBe('и\u0306од');
    expect(correcting([])('и\u0306од')).toBe('и\u0306од');
  });
});

describe('What a Russian word may sound like', () => {
  it.each([
    ['Белеве', [`Бе${A}леве`, `Беле${A}ве`, `Белеве${A}`, 'Бёлеве', 'Белёве', 'Белевё']],
    ['лица', [`ли${A}ца`, `лица${A}`]],
    [`лица${A}`, [`ли${A}ца`, `лица${A}`]],
    ['берёте', [`бе${A}рете`, `бере${A}те`, `берете${A}`, 'бёрете', 'берёте', 'беретё']],
    ['дом', []],
    ['все', ['всё']],
    ['Анна Сергеевна', []],
    ['Smith', []],
  ])('%s', (word, all) => {
    expect(readingsOf(word, 'ru')).toEqual(all);
  });

  it('is for its listener to write in other languages', () => {
    expect(readingsOf('Hermione', 'en')).toEqual([]);
  });
});

describe('A stress that is written down', () => {
  it('is told to GigaEdge in its own way', () => {
    expect(said(`предлагал то во${A}ды с сиропом`)).toEqual(['предлагал то в+оды с сиропом']);
  });

  it('leaves a sentence with a thousand marks no slower than others', () => {
    const start = performance.now();
    russianPieces('а, '.repeat(5000));
    // It took 15 seconds when each mark looked at the whole sentence.
    expect(performance.now() - start).toBeLessThan(3000);
  });

  it('changes nothing in where the pauses are', () => {
    expect(said(`Он, коне${A}чно, ушёл.`)).toEqual(['Он кон+ечно ушёл']);
    expect(russianPieces(correcting([{ word: 'воды', said: `во${A}ды` }])('«Да!» Воды не было.'))).toHaveLength(2);
    expect(said(`живи${A}, но помни`)).toEqual(['жив+и, но помни']);
    expect(said(`в его словах${A}, вероятно, была правда`)).toEqual(['в его словах, вероятно, была правда'.replace(', вероятно,', ' вероятно')]);
    const long =
      'Он томился на набережной, смотрел на волны, которые бились о камни, и думал о том, что завтра утром нужно будет уехать, что поезд уходит рано, а вещи ещё не собраны и письма не написаны.';
    const cuts = (text: string) => said(text).map((piece) => piece.replaceAll('+', ''));
    expect(cuts(long.replace('волны', `во${A}лны`).replace('камни', `ка${A}мни`))).toEqual(said(long));
  });
});
