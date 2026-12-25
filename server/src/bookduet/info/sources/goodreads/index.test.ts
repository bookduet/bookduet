import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { Goodreads } from '.';

const BOOK = {
  bookId: '501',
  workId: '77',
  title: 'The Fifth Kingdom (Kingdoms, #5)',
  bookTitleBare: 'The Fifth Kingdom',
  author: { name: 'John Green' },
  avgRating: '4.08',
  ratingsCount: 15234,
};
const goodreads = new Goodreads();

describe('Goodreads', () => {
  it('reads the rating of all editions from the suggestions of its search box', async () => {
    const found = await goodreads.find(
      wanted('The Fifth Kingdom', 'John Green'),
      fakeAsk({ auto_complete: [{ bookId: '1', title: 'Other' }, BOOK] }).ask,
    );
    expect(found).toMatchObject({
      id: '77',
      value: 4.08,
      outOf: 5,
      ratings: 15234,
      series: { name: 'Kingdoms', number: 5 },
      address: 'https://www.goodreads.com/book/show/501',
    });
  });

  it('asks by the number first', async () => {
    const { ask, asked } = fakeAsk({ '9780000000002': [BOOK], auto_complete: [] });
    expect(await goodreads.find(wanted('Пятое королевство', 'Джон Грин', { isbns: ['9780000000002'] }), ask)).toBeNull();
    expect(asked).toHaveLength(2);
    expect(await goodreads.find(wanted('Fifth Kingdom', 'Green, John', { isbns: ['9780000000002'] }), ask)).toMatchObject({ id: '77' });
  });

  it('gives nothing for another book, and says so when the answer is something else', async () => {
    expect(await goodreads.find(wanted('Towers', 'John Green'), fakeAsk({ auto_complete: [BOOK] }).ask)).toBeNull();
    await expect(goodreads.find(wanted('Towers', 'John Green'), fakeAsk({ auto_complete: { error: 1 } }).ask)).rejects.toThrow(SiteProblem);
  });
});
