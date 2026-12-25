import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { GooglePlay } from '.';

const book = wanted('The Fifth Kingdom', 'John Green');
const items = [
  {
    volumeInfo: { title: 'The Fifth Kingdom', authors: ['John Green'] },
    saleInfo: {
      saleability: 'FOR_SALE',
      buyLink: 'https://play.google.com/store/books/details?id=1',
      retailPrice: { amount: 3.5, currencyCode: 'GBP' },
    },
  },
];
const google = new GooglePlay();

describe('Google Play Books', () => {
  it('is a search without a key, and asks nothing', async () => {
    const { ask, asked } = fakeAsk({});
    expect(await google.offers(book, ask)).toMatchObject([
      { address: 'https://play.google.com/store/search?q=The+Fifth+Kingdom+John+Green&c=books&gl=GB' },
    ]);
    expect(asked).toEqual([]);
  });

  it('has the price with a key, which is never in the address', async () => {
    const { ask, asked } = fakeAsk({ volumes: { items } }, { token: 'secret' });
    expect(await google.offers(book, ask)).toMatchObject([{ address: 'https://play.google.com/store/books/details?id=1', price: '£3.50' }]);
    expect(asked[0].address).not.toContain('secret');
  });

  it('stays a search when the book is not for sale there', async () => {
    const [offer] = await google.offers(book, fakeAsk({ volumes: {} }, { token: 'secret' }).ask);
    expect(offer).not.toHaveProperty('price');
    expect(offer.address).toContain('/store/search');
  });

  it('stays a search when the key is refused or the API is down', async () => {
    const [offer] = await google.offers(book, fakeAsk({ volumes: new SiteProblem('broken', 'status 400') }, { token: 'wrong' }).ask);
    expect(offer).not.toHaveProperty('price');
    expect(offer.address).toContain('/store/search');
  });
});
