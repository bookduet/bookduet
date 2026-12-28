import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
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

  it('is asked for the whole title when the short one finds something else', async () => {
    const other = { key: '/works/OL29W', title: 'Seven Towers', author_name: ['David Green'] };
    const right = {
      ...other,
      key: '/works/OL30W',
      editions: { docs: [{ title: 'Seven Towers', subtitle: 'powerful lessons in all kinds of building' }] },
    };
    const { ask, asked } = fakeAsk({ 'Seven Towers David': { docs: [] }, 'Seven Towers Powerful': { docs: [other, right] } });
    const book = wanted('Seven Towers: Powerful Lessons in All Kinds of Building (Classics)', 'David Green');
    expect(await library.find(book, ask)).toMatchObject({ id: 'OL30W' });
    expect(asked).toHaveLength(2);
  });

  it('is asked by the number first', async () => {
    const { ask, asked } = fakeAsk({ 'isbn:': { docs: [] }, 'search.json': { docs: [doc] } });
    expect(await library.find(wanted('The Wager', 'David Green', { isbns: ['9780000000033'] }), ask)).toMatchObject({ id: 'OL28W' });
    expect(asked).toHaveLength(2);
  });

  describe('reading its file', () => {
    const rows = Array.from({ length: 400 }, (_, at) => ({ id: at + 1 }));
    const where = () => Object.assign(Promise.resolve([]), { orderBy: () => Promise.resolve(rows) });
    const full = { $count: () => Promise.resolve(0), transaction: () => Promise.resolve(), select: () => ({ from: () => ({ where }) }) };
    /** How many of the 8 answers came when [isBroken] says which didn't. */
    const read = async (isBroken: (at: number) => boolean, kind: 'broken' | 'busy' = 'broken') => {
      const { ask } = fakeAsk({ dump: [] });
      let at = 0;
      ask.json = <T>() => (isBroken(at++) ? Promise.reject(new SiteProblem(kind, 'status')) : Promise.resolve({ docs: [doc] } as T));
      let answers = 0;
      for await (const some of new OpenLibrary(full as never).file.read(ask)) answers += some.length;
      return answers;
    };

    it('leaves out what one bad answer had', async () => expect(await read((at) => at === 3 || at === 5)).toBe(6));

    it('stops when the site is down or has had enough', async () => {
      await expect(read((at) => at > 1)).rejects.toThrow('status');
      await expect(read((at) => at === 1, 'busy')).rejects.toThrow('status');
    });
  });
});
