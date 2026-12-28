import { authorKey, authorSound, bareTitle, isbnsOf, languageOf, sameAuthor, sameBook, searchedBy, titleKey, type Recognisable } from './names';

const book = (title: string, author: string, more: Partial<Recognisable> = {}): Recognisable => ({ names: [{ title, author }], ...more });

describe('names', () => {
  it.each([
    ['The Guns of Avalon', 'guns of Avalon'],
    ['Белая гвардия', 'БЕЛАЯ ГВАРДИЯ'],
    ['Белая гвардия', 'Belaya gvardiya'],
    ['Черный маг', 'Чёрный маг'],
    ['Омон Ра', 'Omon Ra'],
    ['Ампир «В»', 'Ампир В'],
    ['Nine Princes in Amber (Amber, #1)', 'Nine Princes in Amber'],
  ])('%s and %s are one title', (one, other) => expect(titleKey(one)).toBe(titleKey(other)));

  it('keeps a title that is all brackets or only an article', () => {
    expect(titleKey('(Untitled)')).toBe('untitled');
    expect(titleKey('A')).toBe('a');
  });

  it.each([
    ['The Academy (The Survivors Book Ten)', 'The Academy'],
    ['Children of Ruin: New intelligences arise in this epic and thrilling sequel', 'Children of Ruin'],
    ['The Girl You Lost: A gripping psychological thriller', 'The Girl You Lost'],
    ['Queste: Septimus Heap Book 4', 'Queste'],
    ['Dungeon Crawler Carl: Dungeon Crawler Carl, Book 1 (Unabridged)', 'Dungeon Crawler Carl'],
    ['The Lady of the Lake: Witcher 5 – Now a major Netflix show', 'The Lady of the Lake'],
    ['Death Bringer: A Funny and Action-Packed Fantasy Novel for Young Readers (Skulduggery Pleasant, Book 6)', 'Death Bringer'],
    ['The Body Keeps the Score: Mind, Brain and Body in the Transformation of Trauma', 'The Body Keeps the Score'],
    ['Тайный город: Роман', 'Тайный город'],
    // What follows is part of these names.
    ['Extinction Point: Kings', 'Extinction Point: Kings'],
    ['The Hobbit: There and Back Again', 'The Hobbit: There and Back Again'],
    ['War and Peace: Volume 2', 'War and Peace: Volume 2'],
    ['Dune: The Graphic Novel', 'Dune: The Graphic Novel'],
    ['A Game of Thrones: The Story Continues Books 1-5', 'A Game of Thrones: The Story Continues Books 1-5'],
    ['2001: A Space Odyssey', '2001: A Space Odyssey'],
    [
      'Chicken Soup for the Soul: 101 Stories to Open the Heart and Rekindle the Spirit',
      'Chicken Soup for the Soul: 101 Stories to Open the Heart and Rekindle the Spirit',
    ],
    ['(Untitled)', '(Untitled)'],
  ])('%s is called %s', (written, called) => expect(bareTitle(written)).toBe(called));

  it('searches for each name once, without what a shop adds', () => {
    const names = [
      { title: 'The Academy (The Survivors Book Ten)', author: 'Nathan Hystad; Marc Vietor' },
      { title: 'The Academy', author: 'Nathan Hystad' },
      { title: 'Академия', author: 'Нейтан Хистад', language: 'ru' },
      { title: 'A third', author: 'Nathan Hystad' },
    ];
    expect(searchedBy(names)).toEqual([
      { title: 'The Academy', author: 'Nathan Hystad', language: undefined },
      { title: 'Академия', author: 'Нейтан Хистад', language: 'ru' },
    ]);
  });

  it.each([
    // Two with one surname stay together.
    ['Arkady and Boris Strugatsky', 'Arkady and Boris Strugatsky'],
    ['Arkady & Boris Strugatsky; A translator', 'Arkady & Boris Strugatsky'],
    ['Homer; Emily Wilson', 'Homer'],
    ['King, Stephen; Straub, Peter', 'King, Stephen'],
    ['Terry Pratchett and Neil Gaiman', 'Terry Pratchett'],
  ])('%s is searched as %s', (author, searched) => expect(searchedBy([{ title: 'A book', author }])[0].author).toBe(searched));

  it.each([
    ['Михаил Булгаков', 'Bulgakov, Mikhail', 'sure'],
    ['Михаил Афанасьевич Булгаков', 'Mikhail Bulgakov', 'sure'],
    ['Фёдор Достоевский', 'Fedor Dostoyevsky', 'sure'],
    ['Terry Pratchett, Neil Gaiman', 'Terry Pratchett', 'sure'],
    ['Terry Pratchett & Neil Gaiman', 'Pratchett, Terry', 'sure'],
    ['Voltaire', 'Voltaire', 'sure'],
    ['Булгаков', 'Mikhail Bulgakov', 'maybe'],
    ['М. Булгаков', 'Михаил Булгаков', 'maybe'],
    ['', 'Михаил Булгаков', 'maybe'],
    ['Michael Crichton', 'Михаил Булгаков', 'no'],
    ['Аркадий Стругацкий', 'Борис Стругацкий', 'no'],
  ])('%s and %s: %s', (one, other, answer) => expect(sameAuthor(one, other)).toBe(answer));

  it('gives an author one key in any order and script', () => {
    expect(authorKey('Bulgakov, Mikhail')).toBe(authorKey('Михаил Булгаков'));
    expect(authorKey('J. R. R. Tolkien')).toBe('tolken');
  });

  it('hears a misspelt name', () => expect(authorSound('пилевен')).toBe(authorSound('Виктор Пелевин')));

  it.each<[string, Recognisable, Recognisable, string]>([
    ['the same words', book('Белая гвардия', 'Михаил Булгаков'), book('Белая гвардия', 'Булгаков Михаил'), 'sure'],
    [
      'a translation the site knows',
      book('The White Guard', 'Mikhail Bulgakov'),
      {
        names: [
          { title: 'Белая гвардия', author: 'Михаил Булгаков' },
          { title: 'The White Guard', author: '' },
        ],
      },
      'sure',
    ],
    ['only a surname', book('The White Guard', 'Bulgakov'), book('The White Guard', 'Mikhail Bulgakov'), 'maybe'],
    ['a missing subtitle', book('The Hobbit', 'J. R. R. Tolkien'), book('The Hobbit: There and Back Again', 'Tolkien'), 'maybe'],
    ['a typing error', book('The Guns of Avalom', 'Roger Zelazny'), book('The Guns of Avalon', 'Roger Zelazny'), 'maybe'],
    [
      'what a shop adds',
      book('Children of Ruin: The epic and thrilling sequel', 'Adrian Tchaikovsky'),
      book('Children of Ruin', 'Adrian Tchaikovsky'),
      'sure',
    ],
    [
      'a subtitle that only describes',
      book('The Wager', 'David Grann'),
      book('The Wager: A Tale of Shipwreck, Mutiny and Murder', 'David Grann'),
      'sure',
    ],
    ['a number behind the title, which may be of a part', book('Queste: Septimus Heap Book 4', 'Angie Sage'), book('Queste', 'Angie Sage'), 'maybe'],
    [
      'a part named after its series',
      book('The Chronicles of Narnia: The Lion, the Witch and the Wardrobe', 'C. S. Lewis'),
      book('The Chronicles of Narnia', 'C. S. Lewis'),
      'maybe',
    ],
    [
      'a part whose name begins with an article',
      book('Outlander: A Breath of Snow and Ashes', 'Diana Gabaldon'),
      book('Outlander', 'Diana Gabaldon'),
      'maybe',
    ],
    ['a volume of the whole', book('Тихий Дон: Роман. Том 2', 'Михаил Шолохов'), book('Тихий Дон', 'Михаил Шолохов'), 'no'],
    ['a volume and a part of it', book('War and Peace: Volume 2, Part 1', 'Leo Tolstoy'), book('War and Peace', 'Leo Tolstoy'), 'no'],
    ['a graphic novel', book('Дюна: графический роман', 'Фрэнк Герберт'), book('Дюна', 'Фрэнк Герберт'), 'maybe'],
    ['a collection', book('Левша: Повести и рассказы', 'Николай Лесков'), book('Левша', 'Николай Лесков'), 'maybe'],
    ['all of them in one', book('Wool: Omnibus Edition', 'Hugh Howey'), book('Wool', 'Hugh Howey'), 'maybe'],
    [
      'one for children',
      book("The Omnivore's Dilemma: Young Readers Edition", 'Michael Pollan'),
      book("The Omnivore's Dilemma", 'Michael Pollan'),
      'maybe',
    ],
    [
      'a numbered part behind its series',
      book('The Dark Tower: Wizard and Glass Book 4', 'Stephen King'),
      book('The Dark Tower', 'Stephen King'),
      'maybe',
    ],
    ['two numbers in the series', book('Queste: Septimus Heap Book 4', 'Angie Sage'), book('Queste (Septimus Heap, #3)', 'Angie Sage'), 'no'],
    ['two different descriptions', book('Sara: A gripping novel', 'Esther Hicks'), book('Sara: A novel of the law', 'Esther Hicks'), 'maybe'],
    ['a part that has a name', book('Extinction Point: Kings', 'Paul Jones'), book('Extinction Point', 'Paul Jones'), 'maybe'],
    [
      'a book of a series named after its first',
      book('How to Train Your Dragon: How to Be a Pirate', 'Cressida Cowell'),
      book('How to Train Your Dragon', 'Cressida Cowell'),
      'maybe',
    ],
    ['a part that is a mystery', book('Nancy Drew: The Mystery at Lilac Inn', 'Carolyn Keene'), book('Nancy Drew', 'Carolyn Keene'), 'maybe'],
    ['a description as a mystery', book('Still Life: A Cozy Mystery', 'Louise Penny'), book('Still Life', 'Louise Penny'), 'sure'],
    ['a part numbered in words', book('The Dark Tower: Wizard and Glass Book Four', 'Stephen King'), book('The Dark Tower', 'Stephen King'), 'maybe'],
    ['a part with a Roman number', book('The Dark Tower: Wizard and Glass Book IV', 'Stephen King'), book('The Dark Tower', 'Stephen King'), 'maybe'],
    [
      'a Russian part numbered in words',
      book('Тихий Дон: Роман в четырех книгах. Книга вторая', 'Михаил Шолохов'),
      book('Тихий Дон', 'Михаил Шолохов'),
      'maybe',
    ],
    ['a graphic novel in brackets', book('Dune (The Graphic Novel)', 'Frank Herbert'), book('Dune', 'Frank Herbert'), 'maybe'],
    ['two graphic novels', book('Dune (The Graphic Novel)', 'Frank Herbert'), book('Dune (Graphic Novel)', 'Frank Herbert'), 'sure'],
    ['a volume in brackets and the whole', book('War and Peace (Volume 2)', 'Leo Tolstoy'), book('War and Peace', 'Leo Tolstoy'), 'maybe'],
    [
      'one for children, in curly quotes',
      book('Hidden Figures: Young Readers’ Edition', 'Margot Shetterly'),
      book('Hidden Figures', 'Margot Shetterly'),
      'maybe',
    ],
    ['one for the young', book('Unbroken: The Young Adult Edition', 'Laura Hillenbrand'), book('Unbroken', 'Laura Hillenbrand'), 'maybe'],
    ['another volume', book('Amber 2', 'Roger Zelazny'), book('Amber 3', 'Roger Zelazny'), 'no'],
    ['another book of the author', book('Dune', 'Frank Herbert'), book('Dune Messiah', 'Frank Herbert'), 'no'],
    ['the same title by another', book('Избранное', 'Михаил Булгаков'), book('Избранное', 'Антон Чехов'), 'no'],
    ['no author', book('Белая гвардия', ''), book('Белая гвардия', 'Михаил Булгаков'), 'maybe'],
    ['a title that is not one', book('', 'Антон Чехов'), book('', 'Антон Чехов'), 'no'],
    ['volumes numbered in brackets', book('War and Peace (Volume 1)', 'Leo Tolstoy'), book('War and Peace (Volume 2)', 'Leo Tolstoy'), 'no'],
    ['volumes numbered in square brackets', book('Naruto [Vol. 3]', 'M. Kishimoto'), book('Naruto [Vol. 4]', 'M. Kishimoto'), 'no'],
    ['Russian volumes', book('Дозор (том 2)', 'Сергей Лукьяненко'), book('Дозор (том 3)', 'Сергей Лукьяненко'), 'no'],
    [
      'a number in brackets on one side',
      book('Nine Princes in Amber (Amber, #1)', 'Roger Zelazny'),
      book('Nine Princes in Amber', 'Roger Zelazny'),
      'sure',
    ],
    [
      'a number of its own, and one of a series in brackets',
      book('The 5th Wave (The 5th Wave, #1)', 'Rick Yancey'),
      book('The 5th Wave', 'Rick Yancey'),
      'sure',
    ],
    ['a title that ends with a number', book('Catch-22 (Catch-22, #1)', 'Joseph Heller'), book('Catch-22', 'Joseph Heller'), 'sure'],
    [
      'a year for a title',
      book('2001: A Space Odyssey (Space Odyssey, #1)', 'Arthur C. Clarke'),
      book('2001: A Space Odyssey', 'Arthur C. Clarke'),
      'sure',
    ],
    ['a Russian title with a number', book('Метро 2033 (Метро, #1)', 'Дмитрий Глуховский'), book('Метро 2033', 'Дмитрий Глуховский'), 'sure'],
    ['a volume and an edition', book('Dune (Dune Chronicles #1)', 'Frank Herbert'), book('Dune (40th Anniversary Edition)', 'Frank Herbert'), 'sure'],
    ['a volume and a Russian edition', book('Дюна (книга 1)', 'Фрэнк Герберт'), book('Дюна (5-е издание)', 'Фрэнк Герберт'), 'sure'],
    ['volumes with ordinals', book('Дозор (1-я книга)', 'Сергей Лукьяненко'), book('Дозор (2-я книга)', 'Сергей Лукьяненко'), 'no'],
    ['volumes of a title with a number', book('Метро 2033 (том 1)', 'Дмитрий Глуховский'), book('Метро 2033 (том 2)', 'Дмитрий Глуховский'), 'no'],
    ['editions of two years', book('Emma (1815)', 'Jane Austen'), book('Emma (2003)', 'Jane Austen'), 'sure'],
    [
      'the same ISBN, long and short, of a translation',
      book('Amber', 'Roger Zelazny', { isbns: ['0-380-80906-0'] }),
      book('Янтарь', 'Роджер Желязны', { isbns: ['9780380809066'] }),
      'sure',
    ],
    ['an ISBN and no author', book('Amber', '', { isbns: ['9780380809066'] }), book('Tales', 'Roger Zelazny', { isbns: ['9780380809066'] }), 'sure'],
    [
      "another author's ISBN",
      book('Dune', 'Frank Herbert', { isbns: ['9780380809066'] }),
      book('Foundation', 'Isaac Asimov', { isbns: ['9780380809066'], authors: ['Isaac Asimov', 'Айзек Азимов'] }),
      'no',
    ],
    [
      "another author's ISBN, in another script",
      book('Dune', 'Frank Herbert', { isbns: ['9780380809066'] }),
      book('Основание', 'Айзек Азимов', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN on two volumes',
      book('Amber 2', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      book('Amber 3', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN on two volumes, one numbered in brackets',
      book('Amber 2', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      book('Amber (Volume 3)', 'Roger Zelazny', { isbns: ['9780380809066'] }),
      'no',
    ],
    [
      'one ISBN, and a series number on one side',
      book('Catch-22 (Catch-22, #1)', 'Joseph Heller', { isbns: ['9780380809066'] }),
      book('Catch-22', 'Joseph Heller', { isbns: ['9780380809066'] }),
      'sure',
    ],
  ])('%s', (_, asked, found, answer) => expect(sameBook(asked, found)).toBe(answer));

  it('keeps only real ISBNs, in their long form', () => expect(isbnsOf(['0380809060', '9780380809066', '123', null])).toEqual(['9780380809066']));

  it.each([
    ['eng', 'en'],
    ['fre', 'fr'],
    ['ru-RU', 'ru'],
    ['English', 'en'],
    ['русский', 'ru'],
    ['Klingon', null],
    ['', null],
    [null, null],
  ])('the language %s is %s', (given, code) => expect(languageOf(given)).toBe(code));
});
