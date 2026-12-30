import { authorOf, dayOf, isbnOf, starsOf, titleAndSeries } from '../files/cells';
import { found } from '../files/found';
import { keepBook } from '../files/limits';
import { oneTable, type HistoryFormat, type Reading } from './format';

/** As livelib-exporter writes them. */
const exported = oneTable(['livelib_book_id', 'title', 'authors'], (books, row) => {
  const isDay = (row.at('date_precision') || 'day') === 'day';
  keepBook(
    books,
    found({
      ...titleAndSeries(row.at('title')),
      author: authorOf(row.at('authors')),
      finishedOn: isDay ? dayOf(row.at('read_date')) : null,
      finished: true,
      stars: starsOf(row.at('rating_10'), 10) ?? starsOf(row.at('rating_5')),
    }),
  );
});

/** As LivelibExport writes them. */
const kept = oneTable(['ID', 'Author', 'Title', 'ISBN', 'My Rating', 'Date Added'], (books, row) => {
  keepBook(
    books,
    found({
      ...titleAndSeries(row.at('Title')),
      author: authorOf(row.at('Author')),
      isbn: isbnOf(row.at('ISBN')),
      finished: true,
      stars: starsOf(row.at('My Rating')),
    }),
  );
});

/**
 * Tables of a reader's own shelf. The site has no export, and point 3.2.11 of its terms (livelib.ru/agreement) forbids
 * programs to read its pages, so this never does.
 */
export const livelib: HistoryFormat = {
  id: 'livelib',
  buys: false,
  begin: () => {
    const [one, other]: Reading[] = [exported(), kept()];
    return { table: (columns) => one.table?.(columns) ?? other.table?.(columns), found: () => one.found() ?? other.found() };
  },
};
