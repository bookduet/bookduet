import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { OpenLibrary } from '.';

const doc = { key: '/works/OL28W', title: 'Wager', author_name: ['David Green'], editions: { docs: [{ title: 'The Wager' }] } };
/** With its file read, and nothing in it. */
const db = {
  select: () => ({ from: () => ({ limit: () => Promise.resolve([{ id: 1 }]), where: () => Promise.resolve([]) }) }),
};
const library = new OpenLibrary(db as never);

describe('Open Library', () => {
  it('is asked for the name of the book, without what a shop adds to it', async () => {
    const { ask, asked } = fakeAsk({ 'search.json': { docs: [doc] } });
    const book = wanted('The Wager: A Tale of Towers, Kings and Murder (Towers Book 2)', 'David Green; Anna Reader');
    expect(await library.find(book, ask)).toMatchObject({ id: 'OL28W' });
    expect(asked.map(({ address }) => new URL(address).searchParams.get('q'))).toEqual(['The Wager David Green']);
  });

  it('is asked by the number first', async () => {
    const { ask, asked } = fakeAsk({ 'isbn:': { docs: [] }, 'search.json': { docs: [doc] } });
    expect(await library.find(wanted('The Wager', 'David Green', { isbns: ['9780000000033'] }), ask)).toMatchObject({ id: 'OL28W' });
    expect(asked).toHaveLength(2);
  });
});
