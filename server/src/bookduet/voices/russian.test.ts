import { russianPieces } from './russian';

const said = (text: string) => russianPieces(text).map((piece) => piece.text);

describe('What GigaEdge is given to say', () => {
  it('is one piece for each sentence, without its full stop, which it reads into the last word', () => {
    expect(russianPieces('Он сел у окна. Кто там? Никто!')).toEqual([
      { text: 'Он сел у окна', pause: 500 },
      { text: 'Кто там', pause: 500 },
      { text: 'Никто!', pause: 500 },
    ]);
  });

  it.each([
    ['изменял часто и, вероятно, поэтому о женщинах отзывался дурно', 'изменял часто и вероятно поэтому о женщинах отзывался дурно'],
    ['думал, что она, наверное, опять встретится', 'думал, что она наверное опять встретится'],
    ['он знал, что, когда рассветёт, всё кончится', 'он знал, что когда рассветёт, всё кончится'],
    ['ни то, и, и другое', 'ни то, и, и другое'],
  ])('has no comma where a reader does not pause: %s', (written, spoken) => {
    expect(said(written)).toEqual([spoken]);
  });

  it.each([
    ['не писала ъ в письмах', 'не писала твёрдый знак в письмах'],
    ['в городе С., где', 'в городе эс, где'],
    ['в городе С. жил доктор', 'в городе эс жил доктор'],
    ['читал А. С. Пушкина у проф. Преображенского', 'читал А. С. Пушкина у проф. Преображенского'],
    ['сидел в павильоне у Верне', 'сидел в павильоне у Верне'],
    ['по-русски и как-нибудь', 'по-русски и как-нибудь'],
  ])('names a letter that stands alone: %s', (written, spoken) => {
    expect(said(written)).toEqual([spoken]);
  });

  it('cuts a sentence that is too long where a clause starts, and never after "и"', () => {
    const long =
      'Он томился на набережной, смотрел на волны, которые бились о камни, и думал о том, что завтра утром нужно будет уехать, что поезд уходит рано, а вещи ещё не собраны и письма не написаны.';
    const pieces = russianPieces(long);
    expect(pieces.map((piece) => piece.text).join(' ')).toBe(long.slice(0, -1));
    expect(pieces.map((piece) => piece.text)).toEqual([
      'Он томился на набережной, смотрел на волны, которые бились о камни,',
      'и думал о том, что завтра утром нужно будет уехать, что поезд уходит рано, а вещи ещё не собраны и письма не написаны',
    ]);
    expect(pieces.map((piece) => piece.pause)).toEqual([150, 500]);
  });

  it.each([
    ['— Отчего бы я мог перестать уважать тебя? — спросил Гуров.', ['— Отчего бы я мог перестать уважать тебя, — спросил Гуров']],
    ['«Не видел ли кто?»', ['«Не видел ли кто»']],
    ['Зачем ты здесь?! Уходи!', ['Зачем ты здесь!', 'Уходи!']],
    ['Твой муж немец? Где он?', ['Твой муж немец?', 'Где он']],
    ['Что ты делаешь?!?', ['Что ты делаешь!']],
    ['Что ты делаешь!?', ['Что ты делаешь!']],
    ['— Это был господин В. — сказал он.', ['— Это был господин В', '— сказал он']],
    ['А что, если он не придёт?', ['А что если он не придёт?']],
    ['— Заче\u0301м он?.. — начал он. — Где она? — спросил он.', ['— Зач+ем он, — начал он', '— Где она, — спросил он']],
  ])('has no question mark where the voice falls: %s', (written, spoken) => {
    expect(said(written)).toEqual(spoken);
  });

  it('goes on sooner with who said it', () => {
    expect(russianPieces('— Твой муж немец? — спросил он. — Да! — Вот как.').map((piece) => piece.pause)).toEqual([300, 500, 500, 500]);
  });

  it('leaves a long sentence whole when there is nowhere to cut it', () => {
    const long = `${'слово '.repeat(60)}конец`;
    expect(said(long)).toEqual([long]);
  });

  it('pauses only a little when the app has cut the sentence at a comma', () => {
    expect(russianPieces('Он сел. И когда рассвело,').map((piece) => piece.pause)).toEqual([500, 150]);
  });

  it('is nothing when there are no words, or only in letters that GigaEdge refuses', () => {
    expect(russianPieces('* * *')).toEqual([]);
    expect(said('«Λόγος». Он закрыл книгу.')).toEqual(['Он закрыл книгу']);
    expect(said(`б${', '.repeat(499)}`).every((piece) => piece.includes('б'))).toBe(true);
    expect(said('iPhone 5')).toEqual(['iPhone 5']);
  });
});
