import type { MetadataCandidate } from '@bookorbit/types';

import type { MetadataProvider } from '../../modules/metadata-fetch/providers/metadata-provider';
import { languageOf, searchedBy, theBook } from '../works/names';
import type { Found, InfoSource } from './info-source';
import { SiteProblem } from './info-source';

/** A service in the way of docs/BUILDING_METADATA_PROVIDERS.md, seen as one of ours. BookOrbit keeps its pace, address checks and key. */
export function externalSource(provider: MetadataProvider): InfoSource {
  return {
    id: provider.key,
    name: provider.label,
    about: 'A service the owner of this server added. Its own page says what it reads.',
    kind: 'Ratings',
    pace: { everyMs: 0 },
    keepsDays: 30,
    find: async (book) => {
      const [name] = searchedBy(book.names);
      try {
        const answers = await provider.search({ title: name.title, author: name.author, isbn: book.isbns[0] });
        return theBook(book, answers.flatMap(foundOf)) ?? null;
      } catch (error) {
        throw new SiteProblem('broken', error instanceof Error ? error.name : 'Error');
      }
    },
  };
}

function foundOf(answer: MetadataCandidate): Found[] {
  const { title, communityRating: value, communityRatingCount } = answer;
  if (!title) return [];
  const language = languageOf(answer.language);
  const author = answer.authors?.join('; ') ?? '';
  const series = answer.seriesName ? { name: answer.seriesName, number: Number(answer.seriesIndex) || null } : null;
  return [
    {
      id: answer.providerId,
      names: [{ title, author, language }],
      isbns: [answer.isbn13, answer.isbn10].flatMap((isbn) => isbn ?? []),
      languages: language ? [language] : [],
      series,
      genres: answer.genres,
      text: answer.description && language ? { language, text: answer.description } : null,
      pages: answer.pageCount,
      cover: answer.coverUrl,
      ...(answer.mediaKind === 'audiobook' ? { audio: true, minutes: minutesOf(answer.durationSeconds) } : {}),
      // One that gives a rating and no number of them has at least one.
      ...(value ? { value, outOf: 5, ratings: communityRatingCount ?? 1 } : {}),
      address: answer.sourceUrl,
    },
  ];
}

const minutesOf = (seconds?: number) => (seconds ? Math.round(seconds / 60) : null);
