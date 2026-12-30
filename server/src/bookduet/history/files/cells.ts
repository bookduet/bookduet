import type { Day } from './found';
import { LIMITS } from './limits';

// What people and programs write in a cell, made into what it means. Null for what can't be read: a wrong date is worse
// than none. The app has the same rules in Cells.kt, and docs/bookduet/rules/history.json has what both must answer.

const NUMBERS = /(\d{1,4})[./\-\s]+(\d{1,2})[./\-\s]+(\d{1,4})(?!\d)/;
const DAY = 86_400_000;
const FIRST_OF_SPREADSHEETS = Date.UTC(1899, 11, 30);

/** The names of the months where most of our readers are, long and short: "мая", "May", "Mai". */
const MONTHS: ReadonlyMap<string, number> = (() => {
  const names = new Map<string, number>();
  for (const language of ['en', 'ru', 'uk', 'de', 'fr', 'es', 'it', 'pt', 'pl', 'nl']) {
    for (const month of ['long', 'short'] as const) {
      for (const day of ['numeric', undefined] as const) {
        const written = new Intl.DateTimeFormat(language, { month, day, timeZone: 'UTC' });
        for (let at = 0; at < 12; at++) {
          const name = written.formatToParts(Date.UTC(2024, at, 15)).find(({ type }) => type === 'month')?.value;
          const plain = name?.toLowerCase().replace(/\.+$/, '');
          if (plain && !names.has(plain)) names.set(plain, at + 1);
        }
      }
    }
  }
  return names;
})();

/** Thrown for the 31st of February: then no other way to read the cell is tried. */
class NoSuchDay extends Error {}

function dayAt(year: number, month: number, day: number): Day {
  const date = new Date(Date.UTC(year, month - 1, day));
  if (year < 1000 || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) throw new NoSuchDay();
  return dayOfMoment(date.getTime());
}

/** The day of a moment, in UTC. */
export const dayOfMoment = (millis: number): Day => new Date(millis).toISOString().slice(0, 10);

/** A day, however it is written. `dayFirst` decides only where both orders are possible, as in 3/5/2025. */
export function dayOf(text: string, dayFirst = true): Day | null {
  try {
    const day = /^\d{5,13}(\.\d+)?$/.test(text) ? dayOfNumber(text.split('.')[0]) : (dayOfNumbers(text, dayFirst) ?? dayOfWords(text));
    return day && day >= '1900' && day < '2101' ? day : null;
  } catch (error) {
    if (error instanceof NoSuchDay) return null;
    throw error;
  }
}

/** Whether 3/5/2025 is the third of May beside `day`, when that tells. */
export function dayFirstIn(day: string): boolean | null {
  const [a, b] = (NUMBERS.exec(day) ?? []).slice(1).map(Number);
  if (a > 12 && a <= 31 && b <= 12) return true;
  if (b > 12 && b <= 31 && a <= 12) return false;
  return null;
}

function dayOfNumber(digits: string): Day | null {
  if (digits.length === 13) return dayOfMoment(Number(digits));
  if (digits.length === 10) return dayOfMoment(Number(digits) * 1000);
  if (digits.length === 8) return dayAt(Number(digits.slice(0, 4)), Number(digits.slice(4, 6)), Number(digits.slice(6)));
  const days = Number(digits);
  return days >= 20_000 && days <= 75_000 ? dayOfMoment(FIRST_OF_SPREADSHEETS + days * DAY) : null;
}

function dayOfNumbers(text: string, dayFirst: boolean): Day | null {
  const written = NUMBERS.exec(text)?.slice(1);
  if (!written) return null;
  const [a, b, c] = written.map(Number);
  if (written[0].length === 4) return b > 12 ? dayAt(a, c, b) : dayAt(a, b, c);
  if (written[2].length !== 4 && written[2].length !== 2) return null;
  const year = written[2].length === 2 ? 2000 + c : c;
  return a > 12 || (b <= 12 && dayFirst) ? dayAt(year, b, a) : dayAt(year, a, b);
}

function dayOfWords(text: string): Day | null {
  const month = (text.match(/\p{L}+/gu) ?? []).map((word) => MONTHS.get(word.toLowerCase())).find(Boolean);
  const numbers = (text.match(/\d+/g) ?? []).filter((each) => each.length <= 4);
  const year = numbers.find((each) => each.length === 4);
  const day = numbers.find((each) => each.length <= 2);
  return month && year && day ? dayAt(Number(year), month, Number(day)) : null;
}

/** Null for what isn't a number, also for nothing. */
export function numberOf(text: string): number | null {
  return /^[+-]?(\d+\.?\d*|\.\d+)(e[+-]?\d+)?$/i.test(text.trim()) ? Number(text) : null;
}

/** On our scale, out of 5. Nobody gives nothing: 0 means the book wasn't rated. */
export function starsOf(text: string, outOf = 5): number | null {
  const drawn = [...text].filter((letter) => letter === '★').length;
  if (drawn > 0) return drawn <= 5 ? drawn : null;
  const [value, ...rest] = text.replaceAll(',', '.').split('/');
  const best = rest.length > 0 ? numberOf(rest.join('/')) : outOf;
  const stars = numberOf(value);
  return stars && best && stars > 0 && stars <= best ? Math.round(((stars * 5) / best) * 100) / 100 : null;
}

/** The long number of a book, also from the short one. Null for what a spreadsheet made of it: 9.78E+12. */
export function isbnOf(text: string): string | null {
  if (/[+.]/.test(text)) return null;
  const digits = text.replace(/[^\dXx]/g, '').toUpperCase();
  const short = `978${digits.slice(0, -1)}`;
  const long = digits.length === 13 && digits.startsWith('97') ? digits : digits.length === 10 ? short + checkOf(short) : '';
  return /^\d{13}$/.test(long) && long.endsWith(checkOf(long.slice(0, -1))) ? long : null;
}

function checkOf(twelve: string): string {
  const sum = [...twelve].reduce((all, digit, at) => all + Number(digit) * (at % 2 === 0 ? 1 : 3), 0);
  return String((10 - (sum % 10)) % 10);
}

const IN_WORDS = (
  'one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen ' + 'eighteen nineteen twenty'
).split(' ');
const IN_SERIES = new RegExp(`^(.+?)\\s*\\(([^()]+?)[,;:]?\\s*(?:#|Book |Series Book |книга )\\s*([\\d.\\-–]+|${IN_WORDS.join('|')})\\)$`, 'iu');
const EDITION = /\s*[([](?:[^()[\]]* Edition|Unabridged|Abridged|Kindle [^()[\]]*)[)\]]/gi;

/** Without long runs of spaces: the expressions would try each place to begin and to end in them. */
const short = (text: string) => text.replace(/\s+/g, ' ').trim().slice(0, LIMITS.letters);

/** The title without what shops add to it, and the series when it was in there: "Dune (Dune Chronicles #1)". */
export function titleAndSeries(text: string): { title: string; series: string | null } {
  const whole = short(text);
  const title = whole.replace(EDITION, '').trim() || whole;
  const [, name, series] = IN_SERIES.exec(title) ?? [];
  return name ? { title: name, series: series.trim() } : { title, series: null };
}

/** The 1 of "Dune (Dune Chronicles #1)". Null for several books in one. */
export function numberInSeries(text: string): number | null {
  const number = IN_SERIES.exec(short(text).replace(EDITION, '').trim())?.[3].toLowerCase();
  if (!number) return null;
  if (/^\d+$/.test(number)) return Number(number);
  return IN_WORDS.indexOf(number) + 1 || null;
}

/** The first author, first name first. `lastFirst` when the list always has "Le Guin, Ursula K.". */
export function authorOf(text: string, lastFirst = false): string {
  const first = text
    .slice(0, LIMITS.letters)
    .split(/[;&]/)
    .find((each) => each.trim());
  const parts = (first ?? '')
    .split(',')
    .map((each) => each.trim())
    .filter(Boolean);
  // "Christie, Agatha" is one author, "Neil Gaiman, Terry Pratchett" are two.
  const isTurned = parts.length === 2 && (lastFirst || !parts[0].includes(' ')) && !parts[1].startsWith('Jr');
  return isTurned ? `${parts[1]} ${parts[0]}` : (parts[0] ?? '');
}
