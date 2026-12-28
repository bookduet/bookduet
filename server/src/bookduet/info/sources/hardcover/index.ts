import { toBearerAuthorization } from '../../../../common/utils/bearer-token.utils';
import { byNumber, searchedBy, theBook } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Search, type Wanted } from '../../info-source';

const API = 'https://api.hardcover.app/v1/graphql';
const QUERY = 'query ($words: String!, $most: Int!) { search(query: $words, query_type: "Book", per_page: $most, page: 1) { error results } }';

interface Answer {
  data?: { search?: { error?: string | null; results?: { hits?: { document?: Book }[] } } };
  errors?: unknown[];
}

interface Book {
  id: string | number;
  slug?: string;
  title?: string;
  author_names?: string[];
  isbns?: string[];
  pages?: number;
  release_year?: number;
  genres?: string[];
  rating?: number;
  ratings_count?: number;
  users_count?: number;
  description?: string;
  image?: { url?: string };
  featured_series?: { position?: number; series?: { name?: string } };
  has_audiobook?: boolean;
}

/** Readers' own catalogue, open to whoever has an account there. */
export class Hardcover implements InfoSource {
  readonly id = 'hardcover';
  readonly name = 'Hardcover';
  readonly kind = 'Ratings';
  // https://docs.hardcover.app/api/getting-started/, read in December 2026.
  readonly about =
    "An official API, with each reader's own token: 60 requests a minute and 5,000 a day. Its averages may be shown when Hardcover is named beside them.";
  readonly needsLogin = true;
  readonly pace = { everyMs: 1100, perDay: 4500 };
  readonly keepsDays = 30;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    // The number of the reader's copy may be that of a lesser entry than the one the book is known by.
    if (book.id) return (await this.named(book, ask)) ?? this.numbered(book, ask);
    return (await this.numbered(book, ask)) ?? this.named(book, ask);
  }

  private async numbered(book: Wanted, ask: Ask): Promise<Found | null> {
    const [isbn] = book.isbns;
    if (!isbn) return null;
    const books = await this.books(isbn, 3, ask);
    return books.find((each) => each.isbns?.includes(isbn) && byNumber(book, each)) ?? null;
  }

  private async named(book: Wanted, ask: Ask): Promise<Found | null> {
    for (const { title, author } of searchedBy(book.names)) {
      const books = await this.books(`${title} ${author}`, 10, ask);
      const found = books.find((each) => each.id === book.id) ?? theBook(book, books);
      if (found) return found;
    }
    return null;
  }

  search(search: Search, ask: Ask): Promise<Found[]> {
    return this.books('author' in search ? search.author : search.text, 25, ask);
  }

  private async books(words: string, most: number, ask: Ask): Promise<Found[]> {
    const headers = { authorization: toBearerAuthorization(ask.token ?? '') };
    const answer = await ask.json<Answer>(API, { headers, body: { query: QUERY, variables: { words, most } } });
    const search = answer?.data?.search;
    if (answer?.errors || !search || search.error) throw new SiteProblem('broken', 'it gave an error instead of books');
    return (search.results?.hits ?? []).flatMap(({ document }) => (document?.title ? [foundOf(document)] : []));
  }
}

function foundOf(book: Book): Found {
  const series = book.featured_series?.series?.name;
  return {
    id: String(book.id),
    names: [{ title: book.title!, author: book.author_names?.[0] ?? '' }],
    authors: book.author_names,
    isbns: book.isbns,
    year: book.release_year,
    series: series ? { name: series, number: book.featured_series?.position } : null,
    genres: book.genres,
    text: book.description ? { language: 'en', text: book.description } : null,
    pages: book.pages,
    cover: book.image?.url,
    audio: book.has_audiobook,
    value: book.rating,
    outOf: 5,
    ratings: book.ratings_count,
    readers: book.users_count,
    address: book.slug ? `https://hardcover.app/books/${book.slug}` : undefined,
  };
}
