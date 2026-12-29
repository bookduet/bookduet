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
  ...recordingOf({ album, title: null, author, file: 'x.m4b', folder }),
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
});

describe('What a recording is called', () => {
  const called = (given: Partial<Parameters<typeof recordingOf>[0]>) =>
    recordingOf({ album: null, title: null, author: null, file: '01.mp3', folder: null, ...given });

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
});
