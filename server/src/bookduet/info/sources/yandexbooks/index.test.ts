import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { YandexBooks } from '.';

const edition = (initUuid: string, total: number, __typename = 'TextBook', name = 'Пятое «королевство»') => ({
  book: { initUuid, name, authors: [{ name: 'Джон Грин' }], auditory: { total } },
  __typename,
});
const page = (...found: object[]) =>
  `<html><script>x.push({"events":[{"type":"next","value":${JSON.stringify({ data: { menu: '{"}' } })}},{"type":"next","value":${JSON.stringify({
    data: { search: { page: [...found, { __typename: 'Bookshelf' }] } },
  })},"id":"1"}]})</script></html>`;
const yandex = new YandexBooks();

describe('Yandex Books', () => {
  it('counts the readers of the edition most people read, and gives no score', async () => {
    const { ask, asked } = fakeAsk({
      '/search/all/': page(edition('a', 90), edition('b', 41000), edition('c', 300, 'AudioBook'), edition('d', 1e6, 'TextBook', 'Башня')),
    });
    const book = wanted('The Fifth Kingdom', 'John Green', {
      names: [
        { title: 'The Fifth Kingdom', author: 'John Green' },
        { title: 'Пятое королевство', author: 'Джон Грин' },
      ],
    });
    const found = await yandex.find(book, ask);
    expect(found).toMatchObject({ id: 'b', readers: 41000, audio: true, address: 'https://books.yandex.ru/books/b' });
    expect(found).not.toHaveProperty('value');
    expect(decodeURIComponent(asked[0].address)).toContain('Пятое королевство Джон Грин');
  });

  it('gives nothing for another book, and takes a page without an answer for a refusal', async () => {
    const find = (html: string) => yandex.find(wanted('Башня', 'Джон Грин'), fakeAsk({ '/search/all/': html }).ask);
    expect(await find(page(edition('a', 9)))).toBeNull();
    expect(await find(page())).toBeNull();
    for (const html of ['<html>SmartCaptcha</html>', '<script>{"type":"next","value":{"data":{"search"'])
      await expect(find(html)).rejects.toThrow(SiteProblem);
  });
});
