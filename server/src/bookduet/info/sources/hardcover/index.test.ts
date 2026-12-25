import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { Hardcover } from '.';

const answer = (...documents: object[]) => ({ data: { search: { error: null, results: { hits: documents.map((document) => ({ document })) } } } });
const BOOK = {
  id: 7,
  slug: 'the-fifth-kingdom',
  title: 'The Fifth Kingdom',
  author_names: ['John Green'],
  isbns: ['9780000000002'],
  rating: 4.21,
  ratings_count: 310,
  users_count: 900,
  genres: ['Fantasy'],
  featured_series: { position: 5, series: { name: 'Kingdoms' } },
};
const hardcover = new Hardcover();

describe('Hardcover', () => {
  it("asks with the reader's token and gives its own numbers", async () => {
    const { ask, asked } = fakeAsk({ graphql: answer(BOOK) }, { token: 'secret' });
    expect(await hardcover.find(wanted('The Fifth Kingdom', 'John Green'), ask)).toMatchObject({
      id: '7',
      value: 4.21,
      outOf: 5,
      ratings: 310,
      readers: 900,
      series: { name: 'Kingdoms', number: 5 },
      address: 'https://hardcover.app/books/the-fifth-kingdom',
    });
    expect(asked[0].options!.headers!.authorization).toBe('Bearer secret');
    expect(asked[0].address).not.toContain('secret');
  });

  it('trusts the number of the book before its title', async () => {
    const book = wanted('Пятое королевство', 'Джон Грин', { isbns: ['9780000000002'] });
    expect((await hardcover.find(book, fakeAsk({ graphql: answer(BOOK) }, { token: 't' }).ask))!.id).toBe('7');
  });

  it('gives nothing for another book, and says so when it answers with an error', async () => {
    const ask = (body: unknown) => fakeAsk({ graphql: body }, { token: 't' }).ask;
    expect(await hardcover.find(wanted('Towers', 'John Green'), ask(answer(BOOK)))).toBeNull();
    expect(await hardcover.find(wanted('Towers', 'John Green'), ask(answer()))).toBeNull();
    await expect(hardcover.search({ text: 'x' }, ask({ errors: [{}] }))).rejects.toThrow(SiteProblem);
  });
});
