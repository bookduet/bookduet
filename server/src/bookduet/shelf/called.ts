import { sql } from 'drizzle-orm';

import { bookMetadata, books } from '../../db/schema';

/** What the library calls a book. Asked together with `bookMetadata`. */
export const CALLED = {
  title: bookMetadata.title,
  author: sql<string | null>`(select string_agg(a.name, ', ' order by ba.display_order, ba.author_id) from public.book_authors ba
    join public.authors a on a.id = ba.author_id where ba.book_id = ${books.id})`,
};
