import { SiteProblem, type Ask, type FoundList, type InfoSource } from '../../info-source';

interface Overview {
  results?: {
    lists?: {
      list_id?: number;
      list_name_encoded?: string;
      display_name?: string;
      books?: { title?: string; author?: string; primary_isbn13?: string; book_image?: string; description?: string }[];
    }[];
  };
}

/** The American bestsellers of the week, a list for each kind of book. */
export class NewYorkTimes implements InfoSource {
  readonly id = 'nytimes';
  readonly name = 'New York Times';
  readonly kind = 'Ratings';
  // https://developer.nytimes.com/docs/books-product/1/overview. Its terms page could not be opened from here in December 2026.
  readonly about =
    "An official API with the reader's own free key, for use that isn't commercial. Lists only, no ratings. One request each half day.";
  readonly needsLogin = true;
  readonly countries = ['US'];
  readonly pace = { everyMs: 12_000, perDay: 500 };
  readonly keepsDays = 7;

  async lists(ask: Ask): Promise<FoundList[]> {
    // The site takes the key nowhere else than in the address.
    const answer = await ask.json<Overview>(
      `https://api.nytimes.com/svc/books/v3/lists/overview.json?api-key=${encodeURIComponent(ask.token ?? '')}`,
    );
    const lists = answer?.results?.lists;
    if (!lists) throw new SiteProblem('broken', 'an answer without lists');
    return lists.flatMap(({ list_id, list_name_encoded, display_name, books }) => {
      const id = list_name_encoded ?? list_id;
      const known = (books ?? []).flatMap((book) => {
        if (!book.title) return [];
        const names = [{ title: capitalised(book.title), author: (book.author ?? '').replace(/ and .*/, ''), language: 'en' }];
        const text = book.description ? { language: 'en', text: book.description } : null;
        const isbns = book.primary_isbn13 ? [book.primary_isbn13] : [];
        return [{ id: book.primary_isbn13 ?? book.title, names, languages: ['en'], isbns, cover: book.book_image, text }];
      });
      return id && known.length > 0 ? [{ id: String(id), name: `New York Times: ${display_name ?? id}`, books: known }] : [];
    });
  }
}

const SMALL = new Set(['a', 'an', 'and', 'at', 'by', 'for', 'from', 'in', 'of', 'on', 'or', 'the', 'to', 'with']);

/** Its titles come in capitals only. */
function capitalised(title: string): string {
  if (title !== title.toUpperCase()) return title;
  const word = (small: string, at: number) => (at > 0 && SMALL.has(small) ? small : small.charAt(0).toUpperCase() + small.slice(1));
  return title.toLowerCase().split(' ').map(word).join(' ');
}
