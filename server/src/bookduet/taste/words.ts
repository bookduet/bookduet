import { genresIn } from '../works/genres';
import { plainWords } from '../works/names';

// Reads what somebody wrote about their taste. It understands genres, and which of them they don't want.

const NOT =
  /(?<!\p{L})(?:без|кроме|ненавижу|не(?!\s+(?:только|против))|no|without|except|never|hate|dislike|avoid|(?:not|cannot|\p{L}*n['’]t)(?!\s+(?:only|just|mind|get enough)))(?!\p{L})/iu;
/** Where something else begins: what is loved after an "and" isn't what was refused before it. */
const PARTS =
  /[.,;:!?\n]|(?<!\p{L})(?:but|но)(?!\p{L})|(?<!\p{L})(?:and|и)(?=\s+(?:(?:I|я|мне)\s+)?(?:love|like|enjoy|prefer|люблю|обожаю|нравится|нравятся)(?!\p{L}))/iu;

export function genresSaid(words: string): { likes: string[]; never: string[] } {
  const said = words.split(PARTS).map((part) => {
    const at = NOT.exec(part)?.index ?? part.length;
    return { likes: genresIn(part.slice(0, at)), never: genresIn(part.slice(at)) };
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
