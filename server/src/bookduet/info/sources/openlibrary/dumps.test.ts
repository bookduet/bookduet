import { fakeAsk } from '../../../../../test/bookduet/fake-ask';
import { countDumps } from './dumps';

describe("Open Library's monthly files", () => {
  it('adds up ratings and shelves of a work, without the burst of 2026', async () => {
    const { ask } = fakeAsk({
      ratings: [
        '/works/OL1W\t/books/OL9M\t5\t2020-01-01',
        '/works/OL1W\t\t4\t2026-10-01',
        '/works/OL1W\t\t4\t2026-06-20',
        '/works/OL2W\t\t4\t2026-06-20',
        '/works/OL3W\t\t9\t2020-01-01',
        'not a line',
      ],
      'reading-log': [
        '/works/OL1W\t\tWant to Read\t2020-01-01',
        '/works/OL1W\t\tAlready Read\t2020-01-01',
        '/works/OL2W\t\tWant to Read\t2020-01-01',
      ],
    });
    expect([...(await countDumps(ask))]).toEqual([[1, { sum: 9, ratings: 2, readers: 2 }]]);
  });
});
