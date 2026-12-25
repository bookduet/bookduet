import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { FantLab } from '.';

// Made up, in the shape of api.fantlab.ru, whose numbers come as text now and then.
const FOUND = [
  { work_id: 10, rusname: 'Рецензия на «Пятое королевство»', all_autor_rusname: 'Анна Петрова', name_eng: 'review' },
  {
    work_id: '11',
    rusname: 'Пятое королевство',
    name: 'The Fifth Kingdom',
    altname: 'Королевство пять; Пятый престол',
    all_autor_rusname: 'Джон Грин',
    all_autor_name: 'John Green',
    name_eng: 'novel',
    midmark_by_weight: ['8.12'],
    markcount: '940',
    year: 1971,
  },
];
const WORK = {
  work_id: '11',
  work_name: 'Пятое королевство',
  work_name_orig: 'The Fifth Kingdom',
  work_name_alts: ['Пятый престол'],
  authors: [
    { type: 'autor', name: 'Джон Грин', name_orig: 'John Green' },
    { type: 'compiler', name: 'Кто-то' },
  ],
  rating: { rating: '8.12', voters: '940' },
  lang_code: 'en',
  work_year: 1971,
  work_description: 'Принц [b]ищет[/b] <a href="/x">дорогу</a>.',
  image: '/images/editions/big/1',
  work_root_saga: [{ work_id: 5, work_name: 'Королевства', work_type: 'цикл' }],
  classificatory: {
    genre_group: [
      { genre_group_id: 2, genre: [{ label: 'Общие характеристики' }] },
      {
        genre_group_id: '1',
        genre: [
          { label: 'Мифология', percent: 0.1 },
          { label: 'Фэнтези', percent: 0.9, genre: [{ label: 'Эпическое фэнтези', percent: 0.9 }] },
        ],
      },
    ],
  },
  translations: [{ lang_code: 'ru', translations: [{ titles: [{ title: 'Пятое царство' }] }] }],
};
const SAGA = {
  work_name: 'Королевства',
  work_name_orig: 'Kingdoms',
  children: [
    { work_id: 1, deep: 1, plus: null, work_type_name: 'novel' },
    { work_id: 2, deep: 1, plus: 1, work_type_name: 'shortstory' },
    { work_id: 3, deep: 1, plus: 1, work_type_name: 'cycle' },
    { work_id: 4, deep: 2, plus: null, work_type_name: 'novel' },
    { work_id: '11', deep: 1, plus: null, work_type_name: 'novel' },
  ],
};
const fantlab = new FantLab();

describe('FantLab', () => {
  it('finds a book by its Russian or its original title, with its rating out of ten', async () => {
    const answers = { 'search-works': FOUND, 'work/11/extended': WORK };
    for (const book of [wanted('Пятое королевство', 'Джон Грин'), wanted('The Fifth Kingdom', 'John Green')]) {
      const found = await fantlab.find(book, fakeAsk({ ...answers, 'work/5/extended': SAGA }).ask);
      expect(found).toMatchObject({
        id: '11',
        value: 8.12,
        outOf: 10,
        ratings: 940,
        address: 'https://fantlab.ru/work11',
        year: 1971,
        language: 'en',
      });
      expect(found!.names[0]).toEqual({ title: 'The Fifth Kingdom', author: 'John Green', language: 'en' });
      expect(found!.names).toContainEqual({ title: 'Пятое царство', author: 'Джон Грин', language: 'ru' });
      expect(found!.genres).toEqual(['Фэнтези', 'Эпическое фэнтези', 'Мифология']);
      expect(found!.text).toEqual({ language: 'ru', text: 'Принц ищет дорогу.' });
    }
  });

  it('counts the main books of a series, not what stands beside them', async () => {
    const { ask } = fakeAsk({ 'work/11/extended': WORK, 'work/5/extended': SAGA });
    expect((await fantlab.find(wanted('x', 'y', { id: '11' }), ask))!.series).toEqual({ name: 'Королевства', original: 'Kingdoms', number: 2 });
  });

  it('gives nothing for another book, another author or no answer', async () => {
    const find = (title: string, author: string, answer: unknown = FOUND) =>
      fantlab.find(wanted(title, author), fakeAsk({ 'search-works': answer }).ask);
    expect(await find('Шестое королевство', 'Джон Грин')).toBeNull();
    expect(await find('Пятое королевство', 'Иван Белый')).toBeNull();
    expect(await find('Пятое королевство', 'Джон Грин', [])).toBeNull();
    expect(await find('Пятое королевство', 'Джон Грин', null)).toBeNull();
  });

  it('searches books only, and by author only that one', async () => {
    const books = await fantlab.search({ author: 'John Green' }, fakeAsk({ 'search-works': FOUND }).ask);
    expect(books.map((book) => book.id)).toEqual(['11']);
    expect(await fantlab.search({ author: 'Иван Белый' }, fakeAsk({ 'search-works': FOUND }).ask)).toEqual([]);
  });

  it('knows which books its readers find alike', async () => {
    const analogs = [{ work_id: 20, rusname: 'Башня', autor1_rusname: 'Пётр Синий', year: 1980 }];
    expect(await fantlab.alike('11', fakeAsk({ 'work/11/analogs': analogs }).ask)).toMatchObject([
      { id: '20', names: [{ title: 'Башня', author: 'Пётр Синий', language: 'ru' }] },
    ]);
  });
});
