import { hasWords, isCutShort, type Piece } from './piece';

const AFTER_SENTENCE = 400;
const AFTER_CLAUSE = 150;

/** Kokoro takes text as it is. */
export function englishPieces(text: string): Piece[] {
  return hasWords(text) ? [{ text: text.trim(), pause: isCutShort(text) ? AFTER_CLAUSE : AFTER_SENTENCE }] : [];
}

/** VoxCPM2 is silent on what is in brackets, and says "III" as "I". */
export function voxPieces(text: string): Piece[] {
  return englishPieces(text)
    .map(({ text, pause }) => ({ text: numbered(unbracketed(text)), pause }))
    .filter((piece) => hasWords(piece.text));
}

function unbracketed(text: string): string {
  return text
    .replace(/\s*\[\d+\]/g, '')
    .replace(/(\p{L})\((\p{L}{1,3})\)/gu, '$1$2')
    .replace(/(^|\s)\((\p{L}{1,4})\)(?=\p{L})/gu, '$1$2')
    .replace(/(\s*)[([{]\s*/g, (_, space: string, at: number, all: string) => {
      const before = all.slice(0, at);
      if (!before || (!space && /([“‘«—–-]|(^|\s)["'])$/.test(before))) return '';
      return /[.,;:!?…—–]$/.test(before) ? ' ' : ', ';
    })
    .replace(/([.,;:!?…]?)\s*[)\]}]+(\.{3}|[.,;:!?…]?)(\s*)/g, (found, inside: string, after: string, space: string, at: number, all: string) => {
      const rest = all.slice(at + found.length);
      const isLast = !rest || (!space && /^[”’"'»—–-]/.test(rest));
      return (/[.!?…]/.test(inside) ? inside : after || inside || (isLast ? '' : ',')) + (isLast ? '' : ' ');
    })
    .trim();
}

const TENS = ['', 'X', 'XX', 'XXX', 'XL', 'L', 'LX', 'LXX', 'LXXX', 'XC'];
const ONES = ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX'];
const TO_NINETEEN =
  ' One Two Three Four Five Six Seven Eight Nine Ten Eleven Twelve Thirteen Fourteen Fifteen Sixteen Seventeen Eighteen Nineteen'.split(' ');
const TIMES_TEN = '  Twenty Thirty Forty Fifty Sixty Seventy Eighty Ninety'.split(' ');

/** In words: a number alone is said unclearly. One letter alone may be a word, or a name. */
function numbered(text: string): string {
  const [roman, tens, ones] = /^(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})\.?$/.exec(text) ?? [];
  if (!roman || roman.replace('.', '').length < 2) return text;
  const number = 10 * TENS.indexOf(tens) + ONES.indexOf(ones);
  if (number < 20) return TO_NINETEEN[number];
  return [TIMES_TEN[Math.floor(number / 10)], TO_NINETEEN[number % 10].toLowerCase()].filter(Boolean).join('-');
}
