import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { Amazon } from '.';

const PAGE = `<html><body><span id="productTitle"> The Fifth Kingdom </span>
<div id="averageCustomerReviews"><span id="acrPopover" title="4.6 out of 5 stars"><span class="a-icon-alt">4.6 out of 5 stars</span></span>
<span id="acrCustomerReviewText">2,345 ratings</span></div></body></html>`;
const book = wanted('The Fifth Kingdom', 'John Green', { isbns: ['9780000000002'] });
const amazon = new Amazon();

describe('Amazon', () => {
  it("opens the book's page on the site of the reader's country", async () => {
    const { ask, asked } = fakeAsk({ '/dp/': PAGE }, { country: 'DE' });
    expect(await amazon.find(book, ask)).toMatchObject({ value: 4.6, outOf: 5, ratings: 2345 });
    expect(asked.map((each) => each.address)).toEqual(['https://www.amazon.de/dp/0000000000']);
  });

  it('asks nothing for a book without a number', async () => {
    const { ask, asked } = fakeAsk({});
    expect(await amazon.find(wanted('The Fifth Kingdom', 'John Green'), ask)).toBeNull();
    expect(asked).toEqual([]);
  });

  it('takes a puzzle for a refusal, and a missing page for no book', async () => {
    await expect(amazon.find(book, fakeAsk({ '/dp/': '<html><form action="/errors/validateCaptcha"></form></html>' }).ask)).rejects.toThrow(
      SiteProblem,
    );
    expect(await amazon.find(book, fakeAsk({ '/dp/': null }).ask)).toBeNull();
  });
});
