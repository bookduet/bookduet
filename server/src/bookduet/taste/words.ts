import { genresIn } from '../works/genres';
import { plainWords } from '../works/names';

// Reads what somebody wrote about their taste. It understands genres, and which of them they don't want.

const NOT = /(?<!\p{L})(без|кроме|ненавижу|не люблю|не нравятся|no|without|except|never|hate|dislike|don['’]t like|do not like)(?!\p{L})/iu;

export function genresSaid(words: string): { likes: string[]; never: string[] } {
  const said = words.split(/[.,;:!?\n]|(?<!\p{L})(?:but|но)(?!\p{L})/u).map((part) => {
    const [wanted, , unwanted = ''] = part.split(NOT, 3);
    return { likes: genresIn(wanted), never: genresIn(unwanted) };
  });
  const never = new Set(said.flatMap((part) => part.never));
  return { likes: [...new Set(said.flatMap((part) => part.likes))].filter((genre) => !never.has(genre)), never: [...never] };
}

/** Whether a text has all the words of a theme in it, whatever their endings: "драконы" is in "про драконов". */
export function hasTheme(theme: string, plain: readonly string[]): boolean {
  const words = plainWords(theme);
  const same = (word: string, other: string) => (word.length < 5 ? other === word : other.startsWith(word.slice(0, Math.max(4, word.length - 2))));
  return words.length > 0 && words.every((word) => plain.some((other) => same(word, other)));
}

/** How much the reader liked it, from -1 to 1. What they only have, or began, says nothing. */
export function weightOf({ stars, finished }: { stars?: number | null; finished?: boolean }): number {
  if (stars) return (stars - 2.5) / 2.5;
  return finished ? 0.4 : 0;
}
