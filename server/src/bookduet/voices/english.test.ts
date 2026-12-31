import { englishPieces, voxPieces } from './english';

describe('What VoxCPM2 is given to say', () => {
  const said = (text: string) => voxPieces(text).map((piece) => piece.text);

  it.each([
    ['I went back (for I had moved away), and rang.', 'I went back, for I had moved away, and rang.'],
    ['She said nothing (nobody did) and left.', 'She said nothing, nobody did, and left.'],
    ['He left (at last).', 'He left, at last.'],
    ['He left (why?).', 'He left, why?'],
    ['(He laughed.)', 'He laughed.'],
    ['“(Softly) Come in.”', '“Softly, Come in.”'],
    ['[Illustration: a door]', 'Illustration: a door'],
    ['Take the book(s) back.', 'Take the books back.'],
    ['A bracket that (never ends.', 'A bracket that, never ends.'],
    ['Nothing to change here.', 'Nothing to change here.'],
  ])('has no brackets, for it is silent on what is in them: %s', (text, spoken) => {
    expect(said(text)).toEqual([spoken]);
  });

  it.each([
    ['III', '3'],
    ['XIV.', '14'],
    ['I', 'I'],
    ['Chapter IV', 'Chapter IV'],
    ['MIX', 'MIX'],
  ])('has the number of a chapter that is nothing but its number: %s', (text, spoken) => {
    expect(said(text)).toEqual([spoken]);
  });

  it('pauses as Kokoro does, which reads the text as it is', () => {
    expect(voxPieces('Yes, * * *,')[0].pause).toBe(englishPieces('Yes,')[0].pause);
    expect(voxPieces('(...)')).toEqual([]);
    expect(englishPieces('(He laughed.)')).toEqual([{ text: '(He laughed.)', pause: 400 }]);
  });
});
