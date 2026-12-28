import { gzipSync } from 'node:zlib';

import type { Web } from '../../src/bookduet/info/sites';

// A few books, and the sites that know them. Every number is made up. A site that isn't here fails the test: no test
// ever asks a real one.

export interface SiteBook {
  id: number;
  title: string;
  author: string;
  /** The Russian names of a foreign book. */
  russian?: { title: string; author: string };
  /** Another title it was printed under. */
  also?: string;
  language: 'en' | 'ru';
  year: number;
  genres: string[];
  series?: [string, number];
  text?: string;
  pages?: number;
  isbn?: string;
  /** The average and how many, on each site. */
  openLibrary?: [number, number];
  fantlab?: [number, number];
  goodreads?: [number, number];
  livelib?: [number, number];
  audible?: { narrator: string; story: [number, number]; voice: [number, number] }[];
  readers?: number;
  apple?: boolean;
  alike?: number[];
}

const pelevin = (id: number, title: string, year: number, fantlab: [number, number], more: Partial<SiteBook> = {}): SiteBook => ({
  ...{ id, title, author: 'Виктор Пелевин', language: 'ru', year, genres: ['Фантастика'], fantlab, livelib: [4.1, 9000 + id], ...more },
});
const amber = (id: number, number: number, title: string, russian: string, more: Partial<SiteBook> = {}): SiteBook => ({
  ...{ id, title, author: 'Roger Zelazny', russian: { title: russian, author: 'Роджер Желязны' }, language: 'en', year: 1968 + 2 * number },
  ...{
    genres: ['Fantasy'],
    series: ['Chronicles of Amber', number],
    fantlab: [8.2, 7000 + id],
    openLibrary: [4.2, 60 + id],
    goodreads: [4.1, 40_000 + id],
    ...more,
  },
});

export const BOOKS: SiteBook[] = [
  {
    ...{
      id: 1,
      title: 'Белая гвардия',
      author: 'Михаил Булгаков',
      language: 'ru',
      year: 1925,
      genres: ['Классика', 'Исторический роман'],
      pages: 312,
    },
    text: 'Киев, зима 1918 года.',
    ...{ openLibrary: [4.1, 100], fantlab: [8.7, 3000], goodreads: [4.1, 15_000], livelib: [4.5, 30_000], alike: [6, 5, 4], isbn: '9785000000014' },
    audible: [
      { narrator: 'Первый чтец', story: [4.5, 300], voice: [4.8, 2000] },
      { narrator: 'Второй чтец', story: [4.4, 90], voice: [3.1, 90] },
    ],
  },
  amber(8, 1, 'Nine Princes in Amber', 'Девять принцев Амбера'),
  amber(3, 2, 'The Guns of Avalon', 'Ружья Авалона', { isbn: '9780000000033' }),
  amber(9, 3, 'Sign of the Unicorn', 'Знак Единорога'),
  amber(7, 5, 'The Courts of Chaos', 'Владения Хаоса', { apple: true, audible: [{ narrator: 'A voice', story: [4.4, 90], voice: [4.6, 80] }] }),
  pelevin(4, 'Ампир «В»', 2006, [7.6, 4100], { audible: [{ narrator: 'Чтец', story: [4.2, 40], voice: [4.4, 40] }] }),
  pelevin(5, 'Ананасная вода', 2010, [7.4, 1200]),
  pelevin(11, 'Омон Ра', 1992, [8.1, 5200], {
    also: 'Омон Ра. Повесть о космонавте',
    apple: true,
    audible: [{ narrator: 'Чтец', story: [4.6, 70], voice: [4.4, 40] }],
  }),
  pelevin(12, 'Generation «П»', 1999, [7.9, 6000], { apple: true }),
  { id: 6, title: 'Черный маг', author: 'Михаил Булгаков', language: 'ru', year: 1928, genres: ['Фэнтези'], fantlab: [8.3, 210] },
  {
    ...{ id: 2, title: 'Life of Pi', author: 'Yann Martel', russian: { title: 'Жизнь Пи', author: 'Янн Мартел' }, language: 'en', year: 2001 },
    ...{ genres: ['Магический реализм', 'Приключения'], fantlab: [8.1, 2100], goodreads: [3.9, 90_000], alike: [11, 4, 6, 1] },
  },
];

const olid = (book: SiteBook) => `OL${book.id}W`;
const fold = (text: string) =>
  text
    .toLowerCase()
    .replace(/[«»"():^/]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
const cyrillic = (text: string) => /\p{Script=Cyrillic}/u.test(text);

/** Those of which the question names the title or the author. */
function asked(question: string, books = BOOKS): SiteBook[] {
  const words = fold(question);
  const names = (book: SiteBook) => [book, ...(book.russian ? [book.russian] : [])].flatMap(({ title, author }) => [fold(title), fold(author)]);
  const [titled, all] = [0, 1].map((from) =>
    books.filter((book) =>
      names(book).some((name, at) => (from === 1 || at % 2 === 0) && (words.includes(name) || (from === 1 && name.includes(words)))),
    ),
  );
  return titled.length > 0 ? titled : all;
}

/** So many whole stars that they make this average. */
const stars = ([average, count]: [number, number]) =>
  Array.from({ length: count }, (_, at) => Math.floor(average) + (at < Math.round((average % 1) * count) ? 1 : 0));

export type Answer = (address: URL, init: RequestInit) => unknown;

const lines = (all: string[]) => new Response(new Uint8Array(gzipSync(all.join('\n'))));

const openLibrary: Answer = ({ pathname, searchParams }) => {
  const rated = BOOKS.filter((book) => book.openLibrary);
  if (pathname.includes('ratings'))
    return lines(rated.flatMap((book) => stars(book.openLibrary!).map((star) => `/works/${olid(book)}\t\t${star}\t2024-01-01`)));
  if (pathname.includes('reading-log')) return lines(rated.map((book) => `/works/${olid(book)}\t\tAlready Read\t2024-01-01`));
  if (pathname.startsWith('/works/')) return { description: BOOKS.find((book) => pathname.includes(olid(book)))?.text };
  const question = [...['q', 'title', 'author'].flatMap((name) => searchParams.get(name) ?? [])].join(' ');
  const keys = question.match(/OL\d+W/g);
  const found = keys ? rated.filter((book) => keys.includes(olid(book))) : asked(question.replace(/^isbn:/, ''), rated);
  return {
    docs: found.map((book) => ({
      ...{ key: `/works/${olid(book)}`, title: book.title, author_name: [book.author], first_publish_year: book.year, subject: book.genres },
      ...{ language: [book.language === 'ru' ? 'rus' : 'eng'], number_of_pages_median: book.pages, cover_i: book.id },
    })),
  };
};

const fantlab: Answer = ({ pathname, searchParams }) => {
  const known = BOOKS.filter((book) => book.fantlab);
  const russian = (book: SiteBook) => book.russian ?? book;
  const names = (book: SiteBook) => ({
    ...{ rusname: russian(book).title, all_autor_rusname: russian(book).author, autor1_rusname: russian(book).author },
    ...(book.russian ? { name: book.title, all_autor_name: book.author, autor1_name: book.author } : {}),
  });
  if (pathname.startsWith('/work/500/'))
    return {
      ...{ work_id: 500, work_name: 'Хроники Амбера', work_name_orig: 'Chronicles of Amber' },
      children: known.filter((each) => each.series).map((each) => ({ work_id: each.id, deep: 1, plus: null, work_type_name: 'novel' })),
    };
  if (pathname === '/search-works')
    return asked(searchParams.get('q')!, known).map((book) => ({
      ...{ work_id: book.id, ...names(book), name_eng: 'novel', year: book.year, midmark_by_weight: [book.fantlab![0]], markcount: book.fantlab![1] },
    }));
  const book = known.find((each) => pathname.startsWith(`/work/${each.id}/`))!;
  if (pathname.endsWith('/analogs')) return (book.alike ?? []).map((id) => ({ work_id: id, ...names(BOOKS.find((each) => each.id === id)!) }));
  return {
    ...{
      work_id: book.id,
      work_name: russian(book).title,
      work_name_orig: book.russian ? book.title : '',
      work_name_alts: book.also ? [book.also] : [],
      lang_code: book.language,
      work_year: book.year,
    },
    ...{ authors: [{ type: 'autor', name: russian(book).author, name_orig: book.author }] },
    ...(book.series ? { work_root_saga: [{ work_id: 500, work_name: 'Хроники Амбера' }] } : {}),
    ...{ rating: { rating: String(book.fantlab![0]), voters: String(book.fantlab![1]) }, work_description: book.text ?? 'О чем-то.' },
    classificatory: { genre_group: [{ genre_group_id: 1, genre: book.genres.map((label, at) => ({ label, percent: 1 - at / 10 })) }] },
  };
};

const goodreads: Answer = ({ searchParams }) =>
  asked(
    searchParams.get('q')!,
    BOOKS.filter((book) => book.goodreads),
  ).map((book) => ({
    ...{ bookId: String(1000 + book.id), workId: String(book.id), title: book.title, author: { name: book.author } },
    ...{ avgRating: String(book.goodreads![0]), ratingsCount: book.goodreads![1] },
  }));

const livelib: Answer = ({ pathname }) => {
  const known = BOOKS.filter((book) => book.livelib);
  if (pathname === '/sitemap.xml') return new Response('<loc>https://www.livelib.ru/docs/books-1.xml</loc>');
  if (pathname.startsWith('/docs/'))
    return new Response(
      known
        .map((book) => `<loc>https://www.livelib.ru/book/${book.id}-${encodeURI(fold(`${book.title} ${book.author}`).replaceAll(' ', '-'))}</loc>`)
        .join('\n'),
    );
  const book = known.find((each) => pathname === `/book/${each.id}`)!;
  const rating = { ratingValue: book.livelib![0] * 2, bestRating: 10, ratingCount: book.livelib![1] };
  const data = { '@graph': [{ '@type': 'Book', name: book.title, author: { name: book.author }, aggregateRating: rating }] };
  return new Response(`<script type="application/ld+json">${JSON.stringify(data)}</script>`);
};

const audible: Answer = ({ searchParams }) => ({
  products: asked(
    searchParams.get('keywords')!,
    BOOKS.filter((book) => book.audible),
  ).flatMap((book) =>
    book.audible!.map(({ narrator, story, voice }, at) => ({
      ...{
        asin: `B${book.id}${at}`,
        title: book.title,
        authors: [{ name: book.author }],
        narrators: [{ name: narrator }],
        runtime_length_min: 600 + at,
      },
      rating: {
        story_distribution: { average_rating: story[0], num_ratings: story[1] },
        performance_distribution: { average_rating: voice[0], num_ratings: voice[1] },
      },
    })),
  ),
});

const charts: Answer = ({ pathname }) => ({
  feed: {
    results: BOOKS.filter((book) => book.apple && !pathname.startsWith('/api/v2/ru/')).map((book) => ({
      id: `a${book.id}`,
      name: book.title,
      artistName: book.author,
    })),
  },
});

const shop: Answer = ({ searchParams }) => ({
  results: asked(
    searchParams.get('term')!,
    BOOKS.filter((book) => book.apple),
  ).map((book) =>
    searchParams.get('entity') === 'ebook'
      ? {
          trackId: book.id,
          trackName: book.title,
          artistName: book.author,
          trackViewUrl: `https://books.apple.com/gb/book/id${book.id}`,
          formattedPrice: '£4.99',
        }
      : {
          collectionId: book.id,
          collectionName: book.title,
          artistName: book.author,
          collectionViewUrl: `https://books.apple.com/gb/audiobook/id${book.id}`,
          collectionPrice: 7.99,
          currency: 'GBP',
        },
  ),
});

const yandex: Answer = ({ pathname }) => {
  const found = asked(decodeURIComponent(pathname.split('/').at(-1)!)).filter((book) => cyrillic(book.title));
  const page = found.map((book) => ({
    __typename: 'TextBook',
    book: { initUuid: `y${book.id}`, name: book.title, authors: [{ name: book.author }], auditory: { total: 100 * book.id } },
  }));
  return new Response(`<script>{"type":"next","value":${JSON.stringify({ data: { search: { page } } })}}</script>`);
};

const SITES: Record<string, Answer> = {
  'openlibrary.org': openLibrary,
  'api.fantlab.ru': fantlab,
  'www.goodreads.com': goodreads,
  'www.livelib.ru': livelib,
  'api.audible.co.uk': audible,
  'rss.marketingtools.apple.com': charts,
  'itunes.apple.com': shop,
  'books.yandex.ru': yandex,
  'librivox.org': () => new Response('', { status: 404 }),
  'api.hardcover.app': () => ({ data: { search: { results: { hits: [] } } } }),
};

/** The sites, and every address they were asked for. A test may put another answer in [sites]. */
export function fakeSites() {
  const asked: string[] = [];
  const sites = { ...SITES };
  const web: Web = async (address, init) => {
    asked.push(address);
    const url = new URL(address);
    const site = sites[url.host];
    if (!site) throw new Error(`No test may ask ${url.host}`);
    const answer = await site(url, init);
    return answer instanceof Response ? answer : Response.json(answer);
  };
  return { web, asked, sites };
}
