import { fakeAsk } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { NewYorkTimes } from '.';

const books = [{ title: "THE KING'S TOWER OF GLASS", author: 'John Green and Ann White', primary_isbn13: '9780000000002', description: 'A tower.' }];
const nytimes = new NewYorkTimes();

describe('New York Times', () => {
  it('reads each list, with titles in ordinary letters', async () => {
    const lists = [
      { list_id: 1, list_name_encoded: 'hardcover-fiction', display_name: 'Hardcover Fiction', books },
      { list_id: 2, books: [] },
    ];
    const { ask, asked } = fakeAsk({ 'overview.json': { results: { lists } } }, { token: 'k&y' });
    expect(await nytimes.lists(ask)).toMatchObject([
      {
        id: 'hardcover-fiction',
        name: 'New York Times: Hardcover Fiction',
        books: [{ names: [{ title: "The King's Tower of Glass", author: 'John Green' }], isbns: ['9780000000002'] }],
      },
    ]);
    expect(asked[0].address).toMatch(/api-key=k%26y$/);
  });

  it('says so when the answer is something else', async () => {
    await expect(nytimes.lists(fakeAsk({ overview: { fault: {} } }).ask)).rejects.toThrow(SiteProblem);
  });
});
