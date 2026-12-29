import { decide, type InLibrary } from './matching';
import { recordingOf } from './recording';

let next = 1;
const inLibrary = (title: string, author: string, more: Partial<InLibrary> = {}): InLibrary => ({
  id: next++,
  title,
  authors: author ? [author] : [],
  isbns: [],
  series: null,
  number: null,
  language: null,
  formats: ['azw3'],
  ...more,
});
const heard = (album: string, author: string | null, folder: string | null = null) => ({
  ...recordingOf({ album, title: null, author, file: 'x.m4b', folder, alone: true }),
  formats: ['m4b'],
});

describe('Finding the book of a recording', () => {
  beforeEach(() => {
    next = 1;
  });

  it.each([
    ['All These Worlds: Bobiverse, Book 3', 'Dennis E. Taylor', 'All These Worlds (Bobiverse Book 3)', 'Dennis Taylor'],
    ['The Academy: The Survivors, Book 10', 'Nathan Hystad', 'The Academy (The Survivors Book Ten)', 'Nathan Hystad'],
    ['Midnight: Skulduggery Pleasant, Book 11', 'Derek Landy', 'Midnight (Skulduggery Pleasant, Book 11)', 'Derek Landy'],
    [
      'Occupied Earth: Ascension Wars, Book 2',
      'Jasper T. Scott',
      'Occupied Earth (The Sequel to First Encounter) (Ascension Wars Book 2)',
      'Jasper T. Scott',
    ],
    [
      "Brother Wulf: Wulf's War: The Spook's Apprentice, Book 3",
      'Joseph Delaney',
      "Brother Wulf: Wulf's War (The Spook's Apprentice: Brother Wulf)",
      'Joseph Delaney',
    ],
    ['We Are Legion (We Are Bob): Bobiverse, Book 1', 'Dennis E. Taylor', 'We Are Legion (We Are Bob) (Bobiverse Book 1)', 'Dennis Taylor'],
    ['Wool (Unabridged)', 'Hugh Howey', 'Wool (Wool Trilogy Series)', 'Hugh Howey'],
    ['Холодный дом', 'Чарльз Диккенс', 'Холодный дом', 'Диккенс Чарльз'],
  ])('is sure of %s', (title, author, there, by) => {
    expect(decide(heard(title, author), [inLibrary(there, by)])).toEqual({ how: 'joined', bookId: 1 });
  });

  it.each([
    ['Red Rising 2 - Golden Son', 'Red Rising', 'asked'],
    ['Foundation and Empire', 'Foundation', 'asked'],
    ['Дозор 2. Дневной дозор', 'Дозор', 'asked'],
    ['Emma: BBC Radio Full-Cast Drama', 'Emma', 'own'],
    ['Dune: The Graphic Novel', 'Dune', 'asked'],
    ['Red Rising Series 2', 'Red Rising', 'asked'],
    ['Red Rising Saga #2', 'Red Rising', 'asked'],
    ['Дозор цикл 2', 'Дозор', 'asked'],
    ['Foundation Trilogy', 'Foundation', 'joined'],
    ['Dune Chronicles', 'Dune', 'joined'],
  ])('does with album %s and title %s what is safe: %s', (album, title, how) => {
    const called = recordingOf({ album, title, author: 'Some Author', file: 'x.m4b', folder: null, alone: true });
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary(title, 'Some Author')]).how).toBe(how);
  });

  it('finds the right one of a series by its album', () => {
    const called = recordingOf({
      album: 'Foundation and Empire',
      title: 'Foundation',
      author: 'Isaac Asimov',
      file: 'x.m4b',
      folder: null,
      alone: true,
    });
    const books = ['Foundation', 'Foundation and Empire'].map((title) => inLibrary(title, 'Isaac Asimov'));
    expect(decide({ ...called, formats: ['m4b'] }, books)).toEqual({ how: 'joined', bookId: 2 });
  });

  it('minds no volume of the series in the name of a file', () => {
    const called = recordingOf({
      album: 'Red Rising',
      title: 'Golden Son',
      author: 'Pierce Brown',
      file: 'Red Rising Vol 2 - Golden Son.m4b',
      folder: null,
      alone: true,
    });
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary('Golden Son', 'Pierce Brown')]).how).toBe('joined');
  });

  it.each([
    ['Overlord', null, 'Some Author - Overlord Vol 2.m4b', 'asked'],
    ['Overlord', null, '02 - Overlord Vol 2.m4b', 'asked'],
    ['Overlord', 'Overlord', 'Some Author. Overlord. Том 2.m4b', 'asked'],
    ['Overlord', null, 'Overlord by Some Author Vol 2.m4b', 'asked'],
    ['Overlord (Light Novel)', 'Overlord', 'Overlord Vol 2.m4b', 'asked'],
    ['Overlord Series', null, 'Overlord, Vol. 2.m4b', 'own'],
    ['Overlord Series', 'Overlord', 'Overlord Vol 2 - The Dark Warrior.m4b', 'asked'],
  ])('does not take album %s and title %s for the first volume when the file is %s: %s', (album, title, file, how) => {
    const called = recordingOf({ album, title, author: 'Some Author', file, folder: null, alone: true });
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary('Overlord', 'Some Author')]).how).toBe(how);
  });

  it.each([
    'Overlord Light Novel Vol 2',
    'Overlord Series Vol 2',
    'Overlord - Some Author - Vol 2',
    'Overlord by S. Author Vol 2',
    'Some Author - Overlord (2015) Vol 2',
    'Vol. 2 - The Dark Warrior',
    'Some Author - Vol 2 - Overlord',
    'Overlord Book 2',
    'Overlord, Book Two (Unabridged)',
    'Overlord 2',
    'Overlord 02 - The Dark Warrior',
    'Overlord #2',
    'Overlord (Vol. 2)',
    'Overlord II',
    'Overlord_2',
    'Overlord ii',
    'Overlord (02) - The Dark Warrior',
    'Overlord [02]',
    'Overlord v2',
    'Overlord 2. The Dark Warrior',
    'Overlord 2, The Dark Warrior',
    'Overlord 2 The Dark Warrior',
    'Overlord_2_The_Dark_Warrior',
    'Overlord 2 Unabridged',
    'Overlord 2 64kbps',
    '02 - The Dark Warrior',
    'The Dark Warrior (Overlord, Book 2)',
    'Some Author - [Overlord 2] - The Dark Warrior',
    'Author Some - Том 2 - Overlord',
    'Overlord т.2',
    'Overlord Кн.2',
    'Overlord. 2 том',
  ])('asks whether %s is Overlord when its tags name no volume', (name) => {
    const called = recordingOf({ album: 'Overlord', title: null, author: 'Some Author', file: `${name}.m4b`, folder: null, alone: true });
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary('Overlord', 'Some Author')]).how).toBe('asked');
  });

  it.each([
    ['Golden Son', 'Red Rising Vol 2 - Golden Son'],
    ['Golden Son', 'Red Rising 2 - Golden Son'],
    ['Golden Son', '02 - Golden Son'],
    ['Golden Son', 'Golden Son (Red Rising, Book 2)'],
    ['Golden Son', 'Golden Son 64 kbps'],
    ['Golden Son', 'Golden Son 2015'],
    ['Golden Son', 'Golden Son (2)'],
    ['Golden Son', 'Golden Son - Copy 2'],
    ['Golden Son', 'Golden Son 1 of 2'],
    ['Golden Son', 'Golden Son 01-16'],
    ['Golden Son', 'Golden Son Disc 1-16'],
    ['Golden Son', 'Golden Son [CD 1-16]'],
    ['Golden Son', 'Golden Son 16 CDs'],
    ['Golden Son', 'Golden Son 15 ч'],
    ['Golden Son', 'Golden Son 64 kbit'],
    ['Golden Son', 'Golden Son 2015-03-12'],
    ['Golden Son', 'Golden Son (Red Rising 2)'],
    ['Golden Son', 'Golden Son 10 hours'],
    ['Golden Son', 'Red Rising II'],
    ['Season of Storms', 'SeasonofStorms_Book6_ep7'],
    ['Golden Son', 'Golden Son Book 1'],
    ['Catch 22', 'Catch 22'],
    ['Malcolm X', 'Some Author - Malcolm X'],
    ['Overlord 2', 'Overlord, Vol 2'],
  ])('is sure of %s when its file is %s', (title, name) => {
    const called = recordingOf({ album: title, title: null, author: 'Some Author', file: `${name}.m4b`, folder: null, alone: true });
    expect(called.title).toBe(title);
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary(title, 'Some Author')]).how).toBe('joined');
  });

  it.each([
    ['Golden Son - Red Rising 2', 'Golden Son'],
    ['Golden Son, Book Two', 'Golden Son'],
    ['Golden Son_ Book II of the Red Rising Trilogy', 'Golden Son'],
    ['Golden Son. Книга вторая', 'Golden Son'],
    ['Golden Son 2 - Red Rising', 'Golden Son, 2'],
    ['Golden Son, Vol. 2', 'Golden Son, Vol. 2'],
  ])('files %s as %s, whatever is asked', (name, title) => {
    const called = recordingOf({ album: 'Golden Son', title: null, author: 'Some Author', file: `${name}.m4b`, folder: null, alone: true });
    expect(called.title).toBe(title);
    expect(decide({ ...called, formats: ['m4b'] }, [inLibrary('Golden Son', 'Some Author')]).how).toBe('asked');
  });

  it('reads a very long name in no time', () => {
    const file = `${'Overlord 2 ([v x '.repeat(400)}.m4b`;
    const start = performance.now();
    recordingOf({ album: 'Overlord', title: 'Overlord', author: 'Some Author', file, folder: null, alone: true });
    expect(performance.now() - start).toBeLessThan(1_000);
  });

  it('tells volumes apart by the names of their files when their tags do not', () => {
    const books = [1, 2, 3].map((n) => inLibrary(`Overlord, Vol. ${n}`, 'Kugane Maruyama'));
    const found = [1, 2, 3].map((n) => {
      const called = recordingOf({
        album: 'Overlord',
        title: null,
        author: 'Kugane Maruyama',
        file: `Overlord, Vol. ${n}.m4b`,
        folder: null,
        alone: true,
      });
      return decide({ ...called, formats: ['m4b'] }, books);
    });
    expect(found).toEqual([1, 2, 3].map((bookId) => ({ how: 'joined', bookId })));
  });

  it.each(['Overlord 2', 'Overlord II', 'Overlord #2'])('finds the second volume in the library by %s alone', (name) => {
    const called = recordingOf({ album: 'Overlord', title: null, author: 'Some Author', file: `${name}.m4b`, folder: null, alone: true });
    const books = ['Overlord', name.replace('#', ''), 'Overlord 3'].map((title) => inLibrary(title, 'Some Author'));
    expect(decide({ ...called, formats: ['m4b'] }, books)).toEqual({ how: 'joined', bookId: books[1].id });
  });

  it('is sure when the series of the book is only in its details', () => {
    const lion = inLibrary('The Lion, the Witch and the Wardrobe', 'C. S. Lewis', { series: 'The Chronicles of Narnia', number: 2 });
    expect(decide(heard('The Lion, the Witch and the Wardrobe: The Chronicles of Narnia, Book 2', 'C. S. Lewis'), [lion]).how).toBe('joined');
  });

  it('does not take one book of a series for another', () => {
    const books = [
      inLibrary("Brother Wulf: Wulf's War (The Spook's Apprentice: Brother Wulf)", 'Joseph Delaney'),
      inLibrary('Children of Time', 'Adrian Tchaikovsky'),
      inLibrary('The Survivors (The Survivors Book One)', 'Nathan Hystad'),
    ];
    expect(decide(heard("Brother Wulf: The Last Spook: The Spook's Apprentice, Book 1", 'Joseph Delaney'), books).how).toBe('own');
    expect(decide(heard('Children of Ruin', 'Adrian Tchaikovsky'), books).how).toBe('own');
    expect(decide(heard('New Horizon: The Survivors, Book 9', 'Nathan Hystad'), books).how).toBe('own');
  });

  it('asks when the name before the colon may be that of the series', () => {
    const first = inLibrary('The Starship in the Stone', 'M.R. Forbes');
    expect(decide(heard('The Starship in the Stone: Dark Wizard, Book 7', 'M.R. Forbes'), [first])).toEqual({ how: 'asked', bookId: 1 });
    expect(decide(heard("Heaven's River: Bobiverse, Book 4", 'Dennis E. Taylor'), [inLibrary("Heaven's River", 'Dennis E. Taylor')]).how).toBe(
      'asked',
    );
    expect(decide(heard('Dune: Book 2', 'Frank Herbert'), [inLibrary('Dune', 'Frank Herbert')]).how).toBe('asked');
  });

  it('asks when the reader is named where the author belongs, but not over a title that many books have', () => {
    const potter = inLibrary("Harry Potter and the Philosopher's Stone", 'J. K. Rowling');
    expect(decide(heard('Harry Potter and the Philosophers Stone', 'Stephen Fry'), [potter]).how).toBe('asked');
    expect(decide(heard('Foundation', 'Scott Brick'), [inLibrary('Foundation', 'Isaac Asimov')]).how).toBe('own');
  });

  it('takes a play on the radio for no reading of the book', () => {
    const study = inLibrary('A Study in Scarlet', 'Arthur Conan Doyle');
    expect(decide(heard('A Study in Scarlet', 'Sir Arthur Conan Doyle'), [study]).how).toBe('joined');
    expect(decide(heard('A Study in Scarlet', 'Sir Arthur Conan Doyle - BBC Radio'), [study]).how).toBe('own');
    expect(decide(heard('A Study in Scarlet: A BBC Full-Cast Dramatisation', 'Arthur Conan Doyle'), [study]).how).toBe('own');
    const maurice = inLibrary('Дюймовочка', 'Ганс Христиан Андерсен');
    expect(decide(heard('Дюймовочка (инсценировка)', 'Ганс Христиан Андерсен'), [maurice]).how).toBe('own');
  });

  it('asks about a book whose author is unknown only when its title says enough', () => {
    expect(decide(heard('Три толстяка', null), [inLibrary('Три толстяка', 'Юрий Олеша')]).how).toBe('asked');
    expect(decide(heard('1', null), [inLibrary('1', 'USER')]).how).toBe('own');
  });

  it('asks when the languages differ', () => {
    const german = inLibrary('1984', 'George Orwell', { language: 'deu' });
    expect(decide({ ...heard('1984', 'George Orwell'), language: 'en' }, [german]).how).toBe('asked');
    expect(decide({ ...heard('1984', 'George Orwell'), language: 'de' }, [german]).how).toBe('joined');
  });

  it('goes by an ISBN', () => {
    const book = inLibrary('Dune', 'Frank Herbert', { isbns: ['9780441013593'] });
    expect(decide({ ...heard('Dune. Deluxe', 'Frank Herbert'), isbns: ['0441013597'] }, [book]).how).toBe('joined');
  });

  it('takes, of several copies, the one that is best to read along with', () => {
    const copies = [
      inLibrary('Sand', 'Hugh Howey', { formats: ['mobi'] }),
      inLibrary('Sand', 'Hugh Howey', { formats: ['fb2'] }),
      inLibrary('Sand', 'Hugh Howey', { formats: ['epub', 'azw3'] }),
    ];
    expect(decide(heard('Sand', 'Hugh Howey'), copies)).toEqual({ how: 'joined', bookId: 3 });
  });

  it('says that it is there already when any copy has a recording', () => {
    const copies = [inLibrary('Sand', 'Hugh Howey', { formats: ['epub'] }), inLibrary('Sand', 'Hugh Howey', { formats: ['mobi', 'mp3'] })];
    expect(decide(heard('Sand', 'Hugh Howey'), copies)).toEqual({ how: 'there', bookId: 2 });
  });

  it('does the same for texts: another format joins, the same one is there', () => {
    const fb2 = inLibrary('Пикник на обочине', 'Аркадий Стругацкий', { formats: ['fb2', 'mp3'] });
    const text = (format: string) => ({
      names: [{ title: 'Пикник на обочине', author: 'Аркадий Стругацкий' }],
      isbns: [],
      shop: null,
      formats: [format],
    });
    expect(decide(text('epub'), [fb2]).how).toBe('joined');
    expect(decide(text('fb2'), [fb2]).how).toBe('there');
  });

  it('does not ask about a book that has no room for it', () => {
    const heavens = inLibrary("Heaven's River", 'Dennis E. Taylor', { formats: ['azw3', 'm4b'] });
    expect(decide(heard("Heaven's River: Bobiverse, Book 4", 'Dennis E. Taylor'), [heavens]).how).toBe('own');
  });

  it('goes by the title of a file when its album is the series', () => {
    const [dune, messiah] = [inLibrary('Dune', 'Frank Herbert'), inLibrary('Dune Messiah', 'Frank Herbert')];
    const tagged = (album: string, title: string, author: string) => ({
      ...recordingOf({ album, title, author, file: 'x.m4b', folder: null, alone: true }),
      formats: ['m4b'],
    });
    expect(decide(tagged('Dune', 'Dune Messiah', 'Frank Herbert'), [dune, messiah])).toEqual({ how: 'joined', bookId: messiah.id });
    expect(decide(tagged('Dune', 'Dune Messiah', 'Frank Herbert'), [dune])).toEqual({ how: 'asked', bookId: dune.id });
    const [first, ninth] = [inLibrary('The Survivors (The Survivors Book One)', 'Nathan Hystad'), inLibrary('New Horizon', 'Nathan Hystad')];
    expect(decide(tagged('The Survivors', 'New Horizon', 'Nathan Hystad'), [first, ninth])).toEqual({ how: 'joined', bookId: ninth.id });
    expect(decide(tagged('Dune', 'Chapter 1', 'Frank Herbert'), [dune])).toEqual({ how: 'joined', bookId: dune.id });
  });

  it('is sure only of a text in the same letters', () => {
    const english = inLibrary('Lolita', 'Vladimir Nabokov', { language: 'en' });
    const russian = inLibrary('Лолита', 'Владимир Набоков', { language: 'ru' });
    expect(decide(heard('Лолита', 'Владимир Набоков'), [english, russian])).toEqual({ how: 'joined', bookId: russian.id });
    expect(decide(heard('Лолита', 'Владимир Набоков'), [english])).toEqual({ how: 'asked', bookId: english.id });
  });

  it('asks when the book says it has another number, or is of another series', () => {
    const starship = (series: string) => inLibrary('The Starship in the Stone', 'M.R. Forbes', { series, number: 1 });
    expect(decide(heard('The Starship in the Stone: Dark Wizard, Book 7', 'M.R. Forbes'), [starship('Dark Wizard')]).how).toBe('asked');
    expect(decide(heard('The Starship in the Stone: Lords of Dark, Book 1', 'M.R. Forbes'), [starship('Wizards of Light')]).how).toBe('asked');
  });

  it('pays no attention to the number of a book without a series', () => {
    const worlds = inLibrary('All These Worlds (Bobiverse Book 3)', 'Dennis Taylor', { number: 1 });
    expect(decide(heard('All These Worlds: Bobiverse, Book 3', 'Dennis E. Taylor'), [worlds]).how).toBe('joined');
  });

  it('is not misled by the marks of a disc or of a whole reading', () => {
    const emma = inLibrary('Emma', 'Jane Austen');
    for (const album of ['Emma CD1', 'Emma - Disc 1', 'Emma (CD 1)', 'Emma (Disc 1 of 9) (Unabridged)'])
      expect(decide(heard(album, 'Jane Austen'), [emma]).how).toBe('joined');
    const worlds = inLibrary('All These Worlds (Bobiverse Book 3)', 'Dennis Taylor');
    expect(decide(heard('All These Worlds: Bobiverse, Book 3 (Unabridged)', 'Dennis E. Taylor'), [worlds]).how).toBe('joined');
  });

  it('knows a play that is there already, and a text about plays', () => {
    const play = inLibrary('The Hobbit (BBC Radio Dramatisation)', 'J.R.R. Tolkien', { formats: ['m4b'] });
    expect(decide(heard('The Hobbit (BBC Radio Dramatisation)', 'J.R.R. Tolkien'), [play]).how).toBe('there');
    expect(decide(heard('The Hobbit', 'J.R.R. Tolkien'), [play]).how).toBe('own');
    const text = inLibrary('Последний спектакль', 'Сергей Иванов', { formats: ['epub'] });
    const epub = { names: [{ title: 'Последний спектакль', author: 'Сергей Иванов' }], shop: null, formats: ['epub'] };
    expect(decide(epub, [text]).how).toBe('there');
    expect(decide(heard('Последний спектакль', 'Сергей Иванов'), [text]).how).toBe('joined');
  });

  it('does not ask about a short title when the author of either is unknown', () => {
    expect(decide(heard('1', 'Jan Kowalski'), [inLibrary('1', '')]).how).toBe('own');
    expect(decide(heard('It', 'Stephen King'), [inLibrary('It', '')]).how).toBe('own');
  });
});

describe('What a recording is called', () => {
  const called = (given: Partial<Parameters<typeof recordingOf>[0]>) =>
    recordingOf({ album: null, title: null, author: null, file: '01.mp3', folder: null, alone: true, ...given });

  it('takes the series and its number out of the name', () => {
    expect(called({ album: "Brother Wulf: Wulf's War: The Spook's Apprentice, Book 3", author: 'Joseph Delaney' })).toMatchObject({
      title: "Brother Wulf: Wulf's War",
      author: 'Joseph Delaney',
      shop: { series: "The Spook's Apprentice", number: 3 },
    });
    expect(called({ album: "Harry Potter and the Philosopher's Stone, Book 1" })).toMatchObject({
      title: "Harry Potter and the Philosopher's Stone",
      shop: { series: null, number: 1 },
    });
    expect(called({ album: 'Machine Learning: New and Collected Stories' })).toMatchObject({
      title: 'Machine Learning: New and Collected Stories',
      shop: null,
    });
    expect(called({ album: 'Wool (Unabridged)' }).title).toBe('Wool');
  });

  it('reads the folder when the files say nothing', () => {
    expect(called({ folder: 'Roger Zelazny - Amber Book 05- The Courts of Chaos  (48 KBps Unabridged)' })).toMatchObject({
      title: 'The Courts of Chaos',
      author: 'Roger Zelazny',
    });
    expect(called({ folder: 'Мартел Янн - Жизнь Пи (Герасимов Вячеслав)' })).toMatchObject({ title: 'Жизнь Пи', author: 'Мартел Янн' });
    expect(called({ folder: 'Stephen_King_-_The_Mist' })).toMatchObject({ title: 'The Mist', author: 'Stephen King' });
    expect(called({ folder: 'Emma' })).toMatchObject({ title: 'Emma', author: '' });
  });

  it('does not use what nobody can read', () => {
    expect(called({ album: '\ufffd\ufffd\ufffd 1', author: '\ufffd\ufffd', folder: 'Теремок' })).toMatchObject({ title: 'Теремок', author: '' });
  });

  it('reads the name of a file that came alone', () => {
    expect(called({ file: 'Jane Austen - Emma.mp3' })).toMatchObject({ title: 'Emma', author: 'Jane Austen' });
  });

  it('reads Russian tags that were written in another encoding', () => {
    expect(called({ album: 'Ïåòåðáóðã Äîñòîåâñêîãî', author: 'Ë. Ìàéîðîâà' })).toMatchObject({
      title: 'Петербург Достоевского',
      author: 'Л. Майорова',
    });
    expect(called({ album: 'Les Misérables', author: 'Abi Daré' })).toMatchObject({ title: 'Les Misérables', author: 'Abi Daré' });
  });

  it('does not take a chapter for the book', () => {
    const chapter = { title: 'Chapter 1', folder: 'Jane Austen - Emma', alone: false };
    expect(called(chapter)).toMatchObject({ title: 'Emma', author: 'Jane Austen' });
    expect(called({ title: 'Глава 1', file: 'Jane Austen - Emma.m4b' })).toMatchObject({ title: 'Emma', author: 'Jane Austen' });
    expect(called({ title: 'Emma', file: 'x.m4b' }).title).toBe('Emma');
  });

  it('reads names with long dashes, and with a number before them', () => {
    expect(called({ file: 'Лев Толстой \u2014 Воскресение.m4b' })).toMatchObject({ title: 'Воскресение', author: 'Лев Толстой' });
    expect(called({ file: 'Jane Austen \u2013 Emma.m4b' })).toMatchObject({ title: 'Emma', author: 'Jane Austen' });
    expect(called({ file: '01 - Emma.m4b' })).toMatchObject({ title: 'Emma', author: '' });
  });

  it('leaves the marks of a disc out', () => {
    expect(called({ album: 'Emma (CD 1)' }).title).toBe('Emma');
  });

  it.each(['1984', '11/22/63', 'Introduction to Algorithms', 'Part of Your World', 'Opening Night'])(
    'takes %s for a title and not for a chapter',
    (title) => {
      expect(called({ title, file: 'x.m4b' }).title).toBe(title);
    },
  );

  it.each(['01', 'Track 3', 'Chapter One', 'Глава первая', 'Prologue', 'Introduction: 1801', '1. Chapter 1', 'Opening Credits'])(
    'takes %s for a chapter',
    (title) => {
      expect(called({ title, file: 'Jane Austen - Emma.m4b' }).title).toBe('Emma');
    },
  );

  it.each([
    '01 Dune',
    'Dune 01',
    'Dune Part 1',
    'Dune: Part 1',
    'Dune - Chapter 1',
    'Dune, Part 1 of 2',
    'Dune - 1965',
    'Dune - 64 kbps',
    'Frank Herbert - Dune',
    'Dune by Frank Herbert',
  ])('knows %s for the title of its album', (title) => {
    expect(called({ album: 'Dune', title, author: 'Frank Herbert' })).toMatchObject({ title: 'Dune', hints: [] });
  });

  it('knows another number for another book', () => {
    for (const title of [
      'Foundation 2',
      'Foundation 02',
      'Foundation, Vol. 2',
      'Foundation, Vol. II',
      'Foundation (Volume Two)',
      'Foundation - Part II',
      'Foundation, Book Two',
    ])
      expect(called({ album: 'Foundation', title, author: 'Isaac Asimov' }).title).toBe(title);
  });

  it.each([
    ['The Survivors', 'The Survivors - 09 - New Horizon'],
    ['Foundation', 'Foundation - 02 - Second Foundation'],
    ['Dune', 'Dune - Dune Messiah'],
    ['Foundation', 'Foundation (2 of 3)'],
    ['Foundation', 'Foundation, Second Volume'],
  ])('takes %s for no more than the series of %s', (album, title) => {
    expect(called({ album, title, author: 'Some Author' })).toMatchObject({ title, hints: [{ title: album }] });
  });

  it('goes by the album when that says which part it is', () => {
    expect(called({ album: 'Foundation, Vol. 2', title: 'Foundation', author: 'Isaac Asimov' })).toMatchObject({
      title: 'Foundation, Vol. 2',
      names: [{ title: 'Foundation, Vol. 2' }],
      hints: [{ title: 'Foundation' }],
    });
  });

  it.each(['Dune - 01 - Prologue', 'Dune, 50th Anniversary Edition', 'Dune (Audiobook)', 'Dune - Book 1', 'Dune - Frank Herbert'])(
    'finds nothing new in %s',
    (title) => {
      expect(called({ album: 'Dune', title, author: 'Frank Herbert' })).toMatchObject({ title: 'Dune', hints: [] });
    },
  );

  it.each([
    ['Foundation Trilogy', 'Foundation'],
    ['Dune Chronicles', 'Dune'],
    ['Red Rising Saga', 'Red Rising'],
  ])('goes by the title when the album %s only names its series', (album, title) => {
    expect(called({ album, title, author: 'Some Author' })).toMatchObject({ title, names: [{ title }], hints: [{ title: album }] });
  });

  it.each(['Foundation, Part Two', 'Foundation 2'])('goes by the album %s for a later one', (album) => {
    expect(called({ album, title: 'Foundation', author: 'Isaac Asimov' })).toMatchObject({ title: album });
  });

  it.each(['Stone', 'Gemini', 'Day One'])('takes %s behind the name of a series for a book of it', (name) => {
    expect(called({ album: 'Saga of Fire', title: `Saga of Fire - ${name}`, author: 'Some Author' })).toMatchObject({
      title: `Saga of Fire - ${name}`,
      hints: [{ title: 'Saga of Fire' }],
    });
  });
});
