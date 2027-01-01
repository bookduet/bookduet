/** A sentence with its paragraph, in which it is the one [at] this place, and the first sentence after that. */
export interface Placed {
  text: string;
  paragraph: string[];
  at: number;
  next: string | null;
}

/** What is to be said. Of a sentence alone nobody knows where it stands. */
export type Told = string | Placed;

export const textOf = (told: Told): string => (typeof told === 'string' ? told : told.text);

/** Of a longer paragraph a part is as good. The phone and the website take the same parts. */
export const MOST_AROUND = 100;

/** The [sentences] of a chapter, whose [paragraphs] have so many of them each. */
export function placed(sentences: string[], paragraphs: number[] | null | undefined): Told[] {
  if (!paragraphs || paragraphs.reduce((sum, many) => sum + many, 0) !== sentences.length) return sentences;
  const all: Placed[] = [];
  for (const many of paragraphs)
    for (let left = many; left > 0; left -= MOST_AROUND) {
      const from = all.length;
      const paragraph = sentences.slice(from, from + Math.min(left, MOST_AROUND));
      const next = sentences[from + paragraph.length] ?? null;
      all.push(...paragraph.map((text, at) => ({ text, paragraph, at, next })));
    }
  return all;
}

// As people who read books aloud pause, less the 200 ms that are left of the silence around each sentence.
const BETWEEN_PARAGRAPHS = 1050;
const BETWEEN_SPEAKERS = 850;
const IN_A_PARAGRAPH: Record<string, number> = { ru: 500 };
const USUAL_IN_A_PARAGRAPH = 300;
const BEFORE_WHO_SAID_IT = 150;

const isSaid = (text: string): boolean => /^[—–“"«„‘]/.test(text);
const startsSmall = (text: string): boolean => /^[^\p{L}\p{N}]*\p{Ll}/u.test(text);

/** In milliseconds. Null when nobody knows what comes after it. */
export function pauseAfter(told: Told, language: string): number | null {
  if (typeof told === 'string') return null;
  const { text, paragraph, at, next } = told;
  const inside = IN_A_PARAGRAPH[language] ?? USUAL_IN_A_PARAGRAPH;
  if (at < paragraph.length - 1) return startsSmall(paragraph[at + 1]) ? BEFORE_WHO_SAID_IT : inside;
  if (next === null) return BETWEEN_PARAGRAPHS;
  // Only a part of a long paragraph.
  if (paragraph.length === MOST_AROUND) return inside;
  // A line of a poem.
  if (/[\p{L}\p{N},;]$/u.test(text) && (/[,;]$/.test(text) || startsSmall(next))) return inside;
  return isSaid(paragraph[0]) && isSaid(next) ? BETWEEN_SPEAKERS : BETWEEN_PARAGRAPHS;
}

/** What is read in one go with this sentence, in which [most] letters are: the melody goes through all of it. */
export function readTogether(told: Told, most: number): { from: number; texts: string[] } {
  if (typeof told === 'string') return { from: 0, texts: [told] };
  let from = 0;
  let long = 0;
  for (const [at, text] of told.paragraph.entries()) {
    if (at > from && long + text.length >= most) {
      if (told.at < at) return { from, texts: told.paragraph.slice(from, at) };
      from = at;
      long = 0;
    }
    long += text.length + 1;
  }
  return { from, texts: told.paragraph.slice(from) };
}
