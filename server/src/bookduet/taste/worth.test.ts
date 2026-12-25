import { goodbooks, madeUp, popularInGenres, usualGenres, worth, type Shelves, type Way } from '../../../test/bookduet/worth';
import { onlyNext, suggest, varied, type Taste } from './mix';
import { weightOf } from './words';

/** What the server does, with every book there is to choose from. */
const ours =
  ({ books }: Shelves, popular = 2): Way =>
  (past, unread) => {
    const read = past.map(({ book }) => book);
    const said: Taste = {
      past: past.map(({ book, stars }) => ({ book, weight: weightOf({ stars, finished: true }) })),
      ...{ genres: new Map(), authors: new Set(), themes: new Set(), popular },
    };
    return varied(suggest(said, onlyNext(unread, books, read), usual.get(books) ?? usual.set(books, usualGenres(books)).get(books)!), 10).map(
      ({ book }) => book,
    );
  };
const usual = new Map<Shelves['books'], Map<string, number>>();

describe('The worth of our suggestions', () => {
  it('finds more of what readers went on to read than a list of popular books does', () => {
    const shelves = madeUp();
    const [mine, theirs] = [worth(shelves, ours(shelves)), worth(shelves, popularInGenres)];
    expect(mine).toBeGreaterThan(theirs * 1.2);
  });

  const folder = process.env.GOODBOOKS ?? '';
  it.runIf(folder)(
    'does so for real readers too',
    () => {
      const shelves = goodbooks(folder)!;
      const found = Object.fromEntries([0, 1, 2, 3].map((popular) => [`ours, popular ${popular}`, worth(shelves, ours(shelves, popular))]));
      const theirs = worth(shelves, popularInGenres);
      console.log(shelves.readers.length, 'readers', { ...found, 'popular in genres': theirs });
      expect(found['ours, popular 2']).toBeGreaterThan(theirs * 1.5);
    },
    600_000,
  );
});
