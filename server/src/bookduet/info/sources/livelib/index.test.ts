import { SiteProblem } from '../../info-source';
import { readPage } from '.';
import { pageKey, pagesIn, partsIn } from './pages';

const page = (book: object) => `<html><head><meta property="book:isbn" content="978-0-00-000000-2">
<script type="application/ld+json">{"@graph":[{"@type":"WebSite","name":"x"},${JSON.stringify({ '@type': 'Book', ...book })}]}</script></head>
<body><span>Прочитали</span> <span>1 204</span><span>Хотят прочитать 9</span></body></html>`;

describe('LiveLib', () => {
  it('reads the rating as its pages show it, out of five', () => {
    const book = {
      name: 'Пятое королевство',
      author: { name: 'Джон Грин' },
      image: { '@type': 'ImageObject', url: 'https://x.test/1.jpg' },
      description: 'Принц<br>ищет дорогу.',
      aggregateRating: { ratingValue: '8.6', bestRating: '10', ratingCount: '3120' },
    };
    expect(readPage('1000000001', page(book))).toMatchObject({
      id: '1000000001',
      names: [{ title: 'Пятое королевство', author: 'Джон Грин', language: 'ru' }],
      isbns: ['978-0-00-000000-2'],
      text: { language: 'ru', text: 'Принц\nищет дорогу.' },
      cover: 'https://x.test/1.jpg',
      value: 4.3,
      outOf: 5,
      ratings: 3120,
      readers: 1204,
      address: 'https://www.livelib.ru/book/1000000001',
    });
  });

  it('takes a book nobody rated, and a page without a book for a refusal', () => {
    expect(readPage('1', page({ name: 'Книга' }))).toMatchObject({ value: null, ratings: 0 });
    expect(() => readPage('1', '<html><script type="application/ld+json">{broken</script></html>')).toThrow(SiteProblem);
  });

  it('finds a page by its title and author, in whichever order the address has them', () => {
    const [found] = pagesIn('<url><loc>https://www.livelib.ru/book/1000000001-belaya-gvardiya-mihail-bulgakov</loc></url>');
    expect(found.id).toBe(1000000001);
    expect(found.key).toBe(pageKey('Белая гвардия Михаил Булгаков'));
    expect(found.key).toBe(pageKey('Михаил Булгаков Белая гвардия'));
    expect(pageKey('Щит и цветы')).toBe(pageKey('schit-i-tsvety'));
    expect(partsIn('<loc>https://www.livelib.ru/docs/books-1.xml</loc><loc>https://www.livelib.ru/docs/authors-1.xml</loc>')).toHaveLength(1);
  });
});
