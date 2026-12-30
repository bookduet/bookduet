import { dayOf, isbnOf, starsOf, titleAndSeries } from '../files/cells';
import { found } from '../files/found';
import { keepBook } from '../files/limits';
import { oneTable, type HistoryFormat } from './format';

/** The file from "Import and export" on goodreads.com. */
export const goodreads: HistoryFormat = {
  id: 'goodreads',
  buys: false,
  begin: oneTable(['Title', 'Author', 'Exclusive Shelf'], (books, row) => {
    const shelf = row.at('Exclusive Shelf');
    const finishedOn = dayOf(row.at('Date Read'), false);
    const finished = shelf === 'read' || finishedOn !== null;
    keepBook(
      books,
      found({
        ...titleAndSeries(row.at('Title')),
        author: row.at('Author'),
        isbn: isbnOf(row.at('ISBN13')) ?? isbnOf(row.at('ISBN')),
        finishedOn,
        finished,
        // Readers make shelves of their own for books they gave up.
        opened: finished || shelf !== 'to-read',
        stars: starsOf(row.at('My Rating')),
        kinds: row
          .at('Bookshelves')
          .split(',')
          .map((kind) => kind.trim().replaceAll('-', ' ')),
      }),
    );
  }),
};
