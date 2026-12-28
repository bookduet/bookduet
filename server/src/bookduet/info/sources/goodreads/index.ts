import { sameBook, searchedBy, theBook } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Wanted } from '../../info-source';
import { link } from '../../links';

const SITE = 'https://www.goodreads.com';

interface Suggestion {
  bookId?: string;
  workId?: string;
  bookTitleBare?: string;
  title?: string;
  author?: { name?: string };
  avgRating?: string | number;
  ratingsCount?: number;
}

/** The most ratings of any site. */
export class Goodreads implements InfoSource {
  readonly id = 'goodreads';
  readonly name = 'Goodreads';
  readonly kind = 'Ratings';
  // https://www.goodreads.com/about/terms (28 April 2021) and /robots.txt, read in December 2026.
  readonly about =
    'No API since 2020. Its terms forbid data mining and robots; its robots.txt leaves the suggestions of its search box open. One request a book, at most 500 a day.';
  readonly askFirst =
    "Goodreads closed its door to other apps and its terms don't allow automated reading. Your server would look up the books you open, one small request each, as its own search box does. Goodreads may block your server's address.";
  readonly pace = { everyMs: 5000, perDay: 500 };
  readonly keepsDays = 60;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const [isbn] = book.isbns;
    if (isbn) {
      const [found, ...others] = await this.books(isbn, ask);
      if (found && others.length === 0 && (book.names.length === 0 || sameBook({ names: book.names }, found) !== 'no')) return found;
    }
    const [{ title, author }] = searchedBy([book.names.find((name) => name.author) ?? book.names[0]]);
    const books = await this.books(`${title} ${author}`, ask);
    return books.find((each) => each.id === book.id) ?? theBook(book, books) ?? null;
  }

  private async books(words: string, ask: Ask): Promise<Found[]> {
    const answer = await ask.json<Suggestion[]>(link(`${SITE}/book/auto_complete`, { format: 'json', q: words }));
    if (!Array.isArray(answer)) throw new SiteProblem('broken', 'an answer without books');
    return answer.flatMap((book) => {
      const title = book.bookTitleBare ?? book.title;
      if (!book.bookId || !title) return [];
      return [
        {
          // One for all editions, unlike the number of the page.
          id: book.workId ?? book.bookId,
          names: [{ title, author: book.author?.name ?? '' }],
          series: seriesIn(book.title),
          value: Number(book.avgRating) || null,
          outOf: 5,
          ratings: book.ratingsCount,
          address: `${SITE}/book/show/${book.bookId}`,
        },
      ];
    });
  }
}

/** "The Fifth Kingdom (Kingdoms, #5)" */
function seriesIn(title?: string): Found['series'] {
  const [, name, number] = /\(([^()]+?),? #([\d.]+)\)$/.exec(title ?? '') ?? [];
  return name ? { name, number: Number(number) || null } : null;
}
