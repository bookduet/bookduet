import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { AppleBooks } from '.';

const chart = (name: string) => ({
  feed: {
    results: [{ id: '9', name, artistName: 'John Green', artworkUrl100: 'https://x.test/a/9.jpg/100x157bb.png', genres: [{ name: 'Fantasy' }] }],
  },
});
const apple = new AppleBooks();

describe('Apple Books', () => {
  it("has the bestsellers of the reader's country, books and audiobooks apart", async () => {
    const { ask, asked } = fakeAsk({ '/gb/books/': chart('The Fifth Kingdom'), '/gb/audio-books/': chart('Towers') });
    const lists = await apple.lists(ask);
    expect(lists.map(({ id, audio }) => [id, audio])).toEqual([
      ['books', false],
      ['audiobooks', true],
    ]);
    expect(lists[0].books[0]).toEqual({
      id: '9',
      names: [{ title: 'The Fifth Kingdom', author: 'John Green' }],
      cover: 'https://x.test/a/9.jpg/600x600bb.jpg',
      genres: ['Fantasy'],
    });
    expect(lists[1].books[0].audio).toBe(true);
    expect(asked).toHaveLength(2);
  });

  it('tells the series from the name of an audiobook', async () => {
    const lists = await apple.lists(fakeAsk({ books: chart('The Fifth Kingdom: Kingdoms, Book 5 (Unabridged)') }).ask);
    expect(lists[0].books[0]).toMatchObject({
      names: [{ title: 'The Fifth Kingdom', author: 'John Green' }],
      series: { name: 'Kingdoms', number: 5 },
    });
    const [{ books }] = await apple.lists(fakeAsk({ books: chart('The Point: Kings: The Point, Book 3 (Unabridged)') }).ask);
    expect(books[0]).toMatchObject({ names: [{ title: 'The Point: Kings' }], series: { name: 'The Point', number: 3 } });
  });

  it('has no list where the shop has no chart', async () => {
    expect(await apple.lists(fakeAsk({ books: { feed: { results: [] } } }, { country: 'RU' }).ask)).toEqual([]);
  });

  it('has no list for a country it knows nothing of, but says so when nothing works', async () => {
    const broken = new SiteProblem('broken', 'status 500');
    const { ask, asked } = fakeAsk({ '/rs/': broken, '/us/': chart('Towers') }, { country: 'RS' });
    expect(await apple.lists(ask)).toEqual([]);
    expect(asked).toHaveLength(2);
    await expect(apple.lists(fakeAsk({ books: broken }, { country: 'RS' }).ask)).rejects.toBe(broken);
    await expect(apple.lists(fakeAsk({ books: broken }, { country: 'US' }).ask)).rejects.toBe(broken);
    const late = new SiteProblem('broken', 'TimeoutError');
    await expect(apple.lists(fakeAsk({ '/gb/': late, '/us/': chart('Towers') }).ask)).rejects.toBe(late);
    const second = fakeAsk({ '/gb/books/': chart('Towers'), '/gb/audio-books/': broken, '/us/': chart('Towers') });
    await expect(apple.lists(second.ask)).rejects.toBe(broken);
  });

  it('gives a price only for the same book', async () => {
    const ebook = {
      trackId: 1,
      trackName: 'The Fifth Kingdom',
      artistName: 'John Green',
      trackViewUrl: 'https://books.apple.com/1',
      formattedPrice: '£4.99',
    };
    const audio = {
      collectionId: 2,
      collectionName: 'The Fifth Kingdom (Unabridged)',
      artistName: 'John Green',
      collectionViewUrl: 'https://books.apple.com/2',
    };
    const answers = { 'entity=ebook': { results: [ebook] }, 'entity=audiobook': { results: [{ ...audio, collectionPrice: 7.99, currency: 'GBP' }] } };
    expect(await apple.offers(wanted('The Fifth Kingdom', 'John Green'), fakeAsk(answers).ask)).toMatchObject([
      { address: 'https://books.apple.com/1', price: '£4.99', audio: false },
      { address: 'https://books.apple.com/2', price: '£7.99', audio: true },
    ]);
    expect(await apple.offers(wanted('Towers', 'John Green'), fakeAsk(answers).ask)).toEqual([]);
    const broken = new SiteProblem('broken', 'status 500');
    const [only, ...others] = await apple.offers(wanted('The Fifth Kingdom', 'John Green'), fakeAsk({ ...answers, 'entity=audiobook': broken }).ask);
    expect([only.price, others]).toEqual(['£4.99', []]);
    await expect(apple.offers(wanted('Towers', 'John Green'), fakeAsk({ entity: broken }).ask)).rejects.toBe(broken);
  });
});
