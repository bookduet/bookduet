// How a book of a history is known again when the history is brought once more, or comes from the phone. The app has the
// same in SearchText.kt, and docs/bookduet/rules/history.json has what both must answer.

/** The last one, U+02BC, is a letter to Unicode. Ukrainian texts use it as an apostrophe. */
const APOSTROPHES = /(?<=\p{L})['‘’ʼ](?=\p{L})/gu;

/** Small letters without accents and punctuation: "Ёлка" and "елка" are the same. */
export function plainText(text: string): string {
  return text
    .replace(APOSTROPHES, ' ')
    .normalize('NFD')
    .replace(/\p{Mn}+/gu, '')
    .toLowerCase()
    .replace(/(?:[^\p{L}\p{N}]|ʼ)+/gu, ' ')
    .trim();
}

/** "Лев Толстой" and "Толстой, Лев" are one author. A book without one is known by its title alone. */
export function sameOf(title: string, author: string): string {
  const names = plainText(author).split(' ').filter(Boolean).sort();
  return [plainText(title), names.join(' ')].filter(Boolean).join('|');
}
