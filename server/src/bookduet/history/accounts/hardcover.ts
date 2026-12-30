import { toBearerAuthorization } from '../../../common/utils/bearer-token.utils';
import { SiteProblem, type Ask } from '../../info/info-source';
import { dayOf, isbnOf } from '../files/cells';
import { found, type FoundPast } from '../files/found';
import { keepBook } from '../files/limits';
import type { HistoryAccount } from './account';

const API = 'https://api.hardcover.app/v1/graphql';
const ONE_PAGE = 100;
const MOST_PAGES = 500;
const [WANTED, READ, IGNORED] = [1, 3, 6];
const QUERY =
  'query Shelves($from: Int!, $count: Int!) { me { user_books(offset: $from, limit: $count, order_by: {id: asc}) { status_id rating ' +
  'first_started_reading_date last_read_date book { title cached_contributors } edition { isbn_10 isbn_13 } } } }';

interface Shelved {
  status_id?: number;
  rating?: number | null;
  first_started_reading_date?: string | null;
  last_read_date?: string | null;
  book?: { title?: string | null; cached_contributors?: unknown } | null;
  edition?: { isbn_10?: string | null; isbn_13?: string | null } | null;
}

/** The reader's own shelves, with their key. */
export const hardcover: HistoryAccount = {
  id: 'hardcover',
  isPublic: false,
  read: async (ask) => {
    const books: FoundPast[] = [];
    for (let page = 0; page < MOST_PAGES; page++) {
      const shelf = await shelfOf(ask, page);
      for (const book of shelf) if (book.status_id !== IGNORED) keepBook(books, bookOf(book));
      if (shelf.length < ONE_PAGE) break;
    }
    return books;
  },
};

async function shelfOf(ask: Ask, page: number): Promise<Shelved[]> {
  const answer = await ask.json<{ data?: { me?: { user_books?: Shelved[] }[] } }>(API, {
    headers: { authorization: toBearerAuthorization(ask.token ?? '') },
    body: { query: QUERY, variables: { from: page * ONE_PAGE, count: ONE_PAGE } },
  });
  const me = answer?.data?.me;
  if (!Array.isArray(me)) throw new SiteProblem('broken', 'no shelves');
  return me[0]?.user_books ?? [];
}

function bookOf({ status_id: status, rating, first_started_reading_date: started, last_read_date: read, book, edition }: Shelved): FoundPast {
  const isRead = status === READ;
  return found({
    title: book?.title?.trim() ?? '',
    author: authorIn(book?.cached_contributors),
    isbn: isbnOf(edition?.isbn_13 ?? '') ?? isbnOf(edition?.isbn_10 ?? ''),
    startedOn: dayOf(started ?? ''),
    finishedOn: isRead ? dayOf(read ?? '') : null,
    finished: isRead,
    opened: status !== WANTED,
    stars: rating && rating > 0 ? rating : null,
  });
}

/** Translators and narrators have a contribution. */
function authorIn(all: unknown): string {
  const contributors = (Array.isArray(all) ? all : []) as { author?: { name?: string }; contribution?: string | null }[];
  const author = contributors.find(({ contribution }) => !contribution || contribution === 'Author') ?? contributors.at(0);
  return author?.author?.name ?? '';
}
