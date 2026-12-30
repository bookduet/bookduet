/** A voice takes only so much at once, and starts sooner with less. */
const LONGEST = 400;
const LETTER = /[\p{L}\p{Nd}]/u;

const segmenters = new Map<string, Intl.Segmenter>();

function segmenterOf(language: string): Intl.Segmenter {
  const known = segmenters.get(language);
  if (known) return known;
  const made = new Intl.Segmenter(language, { granularity: 'sentence' });
  segmenters.set(language, made);
  return made;
}

/** "ru" for "ru-RU" and for "rus": books write languages in their own ways. Null when it is none. */
export function languageOf(said: string | null | undefined): string | null {
  try {
    const { language } = new Intl.Locale(said?.trim().replaceAll('_', '-') ?? '');
    return language.length <= 3 ? language : null;
  } catch {
    return null;
  }
}

/** The sentences of [text], a paragraph without line breaks, as a voice is to say them. */
export function sentencesIn(text: string, language: string | null): string[] {
  if (!LETTER.test(text)) return [];
  return [...segmenterOf(language ?? 'und').segment(text)]
    .flatMap(({ segment }) => [...shorter(segment)])
    .filter((sentence) => LETTER.test(sentence))
    .map((sentence) =>
      sentence
        .replace(/^ +| +$/g, '')
        .replace(/ +/g, ' ')
        .replaceAll('\u00AD', ''),
    );
}

function* shorter(sentence: string): Generator<string> {
  let start = 0;
  while (sentence.length - start > LONGEST) {
    const most = sentence.slice(start, start + LONGEST);
    const mark = Math.max(most.lastIndexOf(','), most.lastIndexOf(';'), most.lastIndexOf(':'));
    const pause = mark > LONGEST / 2 ? mark : most.lastIndexOf(' ');
    const end = start + (pause > 0 ? pause + 1 : LONGEST);
    yield sentence.slice(start, end);
    start = end;
  }
  yield sentence.slice(start);
}
