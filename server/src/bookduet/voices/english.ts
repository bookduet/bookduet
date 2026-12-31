import { hasWords, isCutShort, type Piece } from './piece';

const AFTER_SENTENCE = 400;
const AFTER_CLAUSE = 150;

/** Kokoro takes text as it is. */
export function englishPieces(text: string): Piece[] {
  return hasWords(text) ? [{ text: text.trim(), pause: isCutShort(text) ? AFTER_CLAUSE : AFTER_SENTENCE }] : [];
}

/** VoxCPM2 is silent on what is in brackets, and says "III" as "I". */
export function voxPieces(text: string): Piece[] {
  return englishPieces(text).map(({ text, pause }) => ({ text: numbered(unbracketed(text)), pause }));
}

const isOpening = (text: string): boolean => /(^|[“‘"'«])$/.test(text);
const isClosing = (text: string): boolean => /^($|[”’"'»])/.test(text);

function unbracketed(text: string): string {
  return text
    .replace(/\[\d+\]/g, '')
    .replace(/(\p{L})\((\p{L}{1,3})\)/gu, '$1$2')
    .replace(/\s*[([{]\s*/g, (_, at: number, all: string) => {
      const before = all.slice(0, at);
      if (isOpening(before)) return '';
      return /[.,;:!?…—–]$/.test(before) ? ' ' : ', ';
    })
    .replace(/([.,;:!?…]?)\s*[)\]}]\s*([.,;:!?…]?)\s*/g, (found, inside: string, after: string, at: number, all: string) => {
      const isLast = isClosing(all.slice(at + found.length));
      return (/[.!?…]/.test(inside) ? inside : after || inside || (isLast ? '' : ',')) + (isLast ? '' : ' ');
    })
    .trim();
}

const TENS = ['', 'X', 'XX', 'XXX', 'XL', 'L'];
const ONES = ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX'];

/** One letter alone may be a word, or a name. */
function numbered(text: string): string {
  const number = /^(XL|L|X{0,3})(IX|IV|V?I{0,3})\.?$/.exec(text);
  return number && text.replace('.', '').length > 1 ? String(10 * TENS.indexOf(number[1]) + ONES.indexOf(number[2])) : text;
}
