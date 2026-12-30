import { mainTitlePart } from '../../../../common/text-match/title-match';
import { languageOf, theBook } from '../../../works/names';
import type { Ask, Found, InfoSource, Wanted } from '../../info-source';
import { link } from '../../links';
import { plainText } from '../../texts';

interface Recording {
  id: string;
  title?: string;
  description?: string;
  language?: string;
  copyright_year?: string;
  totaltimesecs?: number;
  url_librivox?: string;
  authors?: { first_name?: string; last_name?: string }[];
  genres?: { name?: string }[];
}

/** Whether there is a free recording, and how long it is. */
export class LibriVox implements InfoSource {
  readonly id = 'librivox';
  readonly name = 'LibriVox';
  readonly kind = 'Facts';
  readonly isFree = true;
  // https://librivox.org/api/info, read in December 2026.
  readonly about = 'An open API without a key, for recordings in the public domain. It asks for a delay between requests; one in two seconds.';
  readonly pace = { everyMs: 2000 };
  readonly keepsDays = 90;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const [{ title }] = book.names;
    const question = { title: `^${mainTitlePart(title).replace(/^(the|an?) /i, '')}`, format: 'json', extended: '1', limit: '20' };
    const answer = await ask.json<{ books?: Recording[] }>(link('https://librivox.org/api/feed/audiobooks', question));
    return theBook(book, (answer?.books ?? []).flatMap(foundOf)) ?? null;
  }
}

function foundOf(recording: Recording): Found[] {
  if (!recording.title) return [];
  const language = languageOf(recording.language);
  const authors = (recording.authors ?? []).map(({ first_name, last_name }) => [first_name, last_name].filter(Boolean).join(' '));
  return [
    {
      id: recording.id,
      names: [{ title: recording.title, author: authors[0] ?? '', language }],
      authors,
      languages: language ? [language] : [],
      genres: recording.genres?.flatMap((genre) => genre.name ?? []),
      text: recording.description && language ? { language, text: plainText(recording.description) } : null,
      audio: true,
      minutes: recording.totaltimesecs ? Math.round(recording.totaltimesecs / 60) : null,
      address: recording.url_librivox,
    },
  ];
}
