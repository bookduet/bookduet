import { authorOf, dayOf, isbnOf, starsOf, titleAndSeries } from '../files/cells';
import { found } from '../files/found';
import { keepBook } from '../files/limits';
import { oneTable, type HistoryFormat } from './format';

/** The file from "Manage your data" on app.thestorygraph.com. */
export const storygraph: HistoryFormat = {
  id: 'storygraph',
  buys: false,
  begin: oneTable(['Title', 'Authors', 'Read Status'], (books, row) => {
    const status = row.at('Read Status');
    // "2021/05/10-2021/05/15, 2023/01/02-2023/01/09"
    const first = row.at('Dates Read').split(',')[0].split('-')[0];
    keepBook(
      books,
      found({
        ...titleAndSeries(row.at('Title')),
        author: authorOf(row.at('Authors')),
        isbn: isbnOf(row.at('ISBN/UID')),
        startedOn: dayOf(first),
        finishedOn: status === 'read' ? dayOf(row.at('Last Date Read')) : null,
        finished: status === 'read',
        opened: status !== 'to-read',
        stars: starsOf(row.at('Star Rating')),
        kinds: row
          .at('Tags')
          .split(',')
          .map((kind) => kind.trim()),
      }),
    );
  }),
};
