import { fakeAsk } from '../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info/info-source';
import { found, type FoundPast } from '../files/found';
import { fantlab } from './fantlab';
import { hardcover } from './hardcover';

// The answers have the shape of the sites', with made-up readers. The app's tests of the same sites expect the same.

describe('FantLab', () => {
  const mark = (title: string, stars: number) => ({
    ...{ mark: `${stars}`, mark_date: '2026-12-09 18:32:35', work_id: '1', work_author: 'Роджер Желязны', work_author_orig: 'Roger Zelazny' },
    ...{ work_name: title, work_name_orig: 'Nine Princes in Amber', work_type: 'роман', work_image: null },
  });

  it('finds a reader by name or by the address of the page', async () => {
    const reader = { user_id: '123', login: 'reader', markcount: '248' };
    const { ask, asked } = fakeAsk({ 'usersearch=a reader': { user_id: 123 }, 'user/123': reader });
    const profile = { id: '123', name: 'reader', books: 248 };
    expect(await fantlab.find!(' a reader ', ask)).toEqual(profile);
    expect(await fantlab.find!('https://fantlab.ru/user123/markspage1', ask)).toEqual(profile);
    expect(asked).toHaveLength(3);
  });

  it('says when there is nobody of that name', async () => {
    const { ask } = fakeAsk({ usersearch: { user_id: 0 }, 'user/9': null });
    expect(await fantlab.find!('nobody', ask)).toBeNull();
    expect(await fantlab.find!('https://fantlab.ru/user9', ask)).toBeNull();
  });

  it('reads every page of the ratings', async () => {
    const full = Array.from({ length: 200 }, (_, at) => mark(`Книга ${at}`, 8));
    const { ask } = fakeAsk({ 'marks?page=1&': { items: full }, 'marks?page=2&': { items: [mark('Девять принцев Амбера', 9), mark('', 9)] } });
    const books = await fantlab.read(ask, '123');
    // The second had only the name it was written under.
    expect(books).toHaveLength(202);
    expect(books[200]).toEqual(found({ title: 'Девять принцев Амбера', author: 'Роджер Желязны', finished: true, stars: 4.5, kinds: ['роман'] }));
    expect(books[201].title).toBe('Nine Princes in Amber');
  });

  it('is a problem when it answers something else', async () => {
    await expect(fantlab.read(fakeAsk({ marks: { error: 'x' } }).ask, '1')).rejects.toThrow(SiteProblem);
    expect(await fantlab.read(fakeAsk({ marks: null }).ask, '1')).toEqual([]);
  });
});

describe('Hardcover', () => {
  const book = (status: number, title = 'Белая гвардия') => ({
    ...{ status_id: status, rating: 4.5, first_started_reading_date: '2025-04-21', last_read_date: '2025-05-03' },
    book: {
      title,
      cached_contributors: [
        { author: { name: 'A Translator' }, contribution: 'Translator' },
        { author: { name: 'Михаил Булгаков' }, contribution: null },
      ],
    },
    edition: { isbn_10: '0306406152', isbn_13: null },
  });
  const shelf = (...books: object[]) => ({ data: { me: [{ user_books: books }] } });

  it('reads the shelves with the key', async () => {
    const { ask, asked } = fakeAsk({ graphql: shelf(book(3), book(1, 'Dune'), book(5, 'Ulysses'), book(6, 'Ignored')) }, { token: 'secret' });
    const all = { author: 'Михаил Булгаков', isbn: '9780306406157', startedOn: '2025-04-21', stars: 4.5 };
    expect(await hardcover.read(ask, '')).toEqual<FoundPast[]>([
      found({ title: 'Белая гвардия', ...all, finishedOn: '2025-05-03' }),
      found({ title: 'Dune', ...all }),
      found({ title: 'Ulysses', ...all, opened: true }),
    ]);
    expect(asked[0].options!.headers!.authorization).toBe('Bearer secret');
  });

  it('asks for page after page', async () => {
    const pages = [shelf(...Array.from({ length: 100 }, (_, at) => book(3, `Book ${at}`))), shelf(book(3))];
    const { ask, asked } = fakeAsk({}, { token: 'secret' });
    const json = async <T>(address: string, options?: object) => {
      asked.push({ address, options });
      return Promise.resolve(pages.shift() as T);
    };
    expect(await hardcover.read({ ...ask, json }, '')).toHaveLength(101);
    expect(asked.map(({ options }) => (options!.body as { variables: object }).variables)).toEqual([
      { from: 0, count: 100 },
      { from: 100, count: 100 },
    ]);
  });

  it('is a problem when it answers with an error', async () => {
    await expect(hardcover.read(fakeAsk({ graphql: { errors: [{ message: 'no' }] } }).ask, '')).rejects.toThrow(SiteProblem);
  });
});
