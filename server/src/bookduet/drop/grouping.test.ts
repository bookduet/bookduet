import { booksOf, mayBelong, type AudioFile } from './grouping';

const file = (path: string, album: string | null = null, minutes = 60, title: string | null = null): AudioFile => ({
  path,
  format: path.split('.').pop()!,
  album,
  title,
  seconds: minutes * 60,
});
const paths = (files: AudioFile[], loose = false) => booksOf(files, loose).map((book) => book.map((each) => each.path));

describe('Audio files of one folder, told apart as books', () => {
  it('makes a book of each M4B in a folder of unrelated ones', () => {
    expect(
      paths([
        file('1984_ep7.m4b', '1984', 660),
        file('AnimalFarm_ep9.m4b', 'Animal Farm', 204),
        file('TheMist_ep6.m4b', 'The Mist', 72),
        file('Untagged.m4b', null, 300),
        file('Other.m4b', null, 300),
      ]),
    ).toEqual([['1984_ep7.m4b'], ['AnimalFarm_ep9.m4b'], ['Other.m4b'], ['Untagged.m4b'], ['TheMist_ep6.m4b']]);
  });

  it('keeps the same recording twice as two, so that the second is found to be there already', () => {
    expect(paths([file('SimplePath_ep5.m4b', 'The Simple Path', 396), file('SimplePath_ep6.m4b', 'The Simple Path', 396)])).toHaveLength(2);
    expect(paths([file('Dust.m4b', 'Dust', 726), file('Dust (1).m4b', 'Dust', 726)])).toHaveLength(2);
  });

  it('joins the parts of one M4B book', () => {
    expect(paths([file('Dune - Part 1.m4b', 'Dune', 500), file('Dune - Part 2.m4b', 'Dune', 520)])).toHaveLength(1);
    expect(paths([file('Dune 1.m4b', 'Dune (Disc 1)', 500), file('Dune 2.m4b', 'Dune (Disc 2)', 520)])).toHaveLength(1);
    expect(paths([file('01.m4b', null, 30), file('02.m4b', null, 41)])).toHaveLength(1);
  });

  it('joins short M4B chapters whatever they are called, and keeps whole books of one series apart', () => {
    expect(paths([file('01 The Riddle House.m4b', 'Goblet', 40), file('02 The Scar.m4b', 'Goblet', 35)])).toHaveLength(1);
    expect(paths([file('Odyssey I.m4b', 'Odyssey of the West', 516), file('Odyssey IV.m4b', 'Odyssey of the West', 492)])).toHaveLength(2);
  });

  it('takes a folder of MP3s for one book, however badly it is tagged', () => {
    const jazz = [1, 2, 3].map((n) => file(`0${n}.mp3`, n < 3 ? 'Jazz: The First Hundred Years' : 'How To Listen To Jazz', 30));
    expect(paths(jazz)).toHaveLength(1);
    expect(paths([file('Koshkin dom - 1.mp3'), file('Koshkin dom - 2.mp3')])).toHaveLength(1);
    expect(paths([file('Lisa_i_drozd.mp3'), file('Kurochka_Ryaba.mp3')])).toHaveLength(1);
  });

  it('tells MP3s apart when each says it is another book', () => {
    expect(paths([file('a.mp3', 'Emma', 600), file('b.mp3', 'Persuasion', 500)])).toHaveLength(2);
    expect(paths([file('a.mp3', 'Emma (CD 1)', 60), file('b.mp3', 'Emma (CD 2)', 60)])).toHaveLength(1);
  });

  it('does not mix formats', () => {
    expect(paths([file('Emma.m4b', 'Emma', 600), file('01.mp3', 'Emma', 30), file('02.mp3', 'Emma', 30)])).toEqual([
      ['01.mp3', '02.mp3'],
      ['Emma.m4b'],
    ]);
  });

  it('keeps MP3s of several books apart that are numbered alike', () => {
    const three = (name: string) => [1, 2, 3].map((n) => file(`${name} ${n}.mp3`, name, 30));
    expect(paths([...three('Emma'), ...three('Persuasion')])).toHaveLength(2);
    const disc = (n: number, album: string) => [1, 2].map((track) => file(`CD ${n}/0${track}.mp3`, album, 30));
    expect(paths([...disc(1, 'Jazz'), ...disc(2, 'How to Listen')])).toHaveLength(1);
  });

  it('takes no MP3 of many hours for a chapter, unless it says so', () => {
    expect(paths([file('a.mp3', 'Emma', 900), file('b.mp3', 'Persuasion', 480), file('c.mp3', null, 660)])).toHaveLength(3);
    expect(paths([file('Jane Austen - Emma.mp3', null, 900), file('Jane Austen - Persuasion.mp3', null, 480)])).toHaveLength(2);
    expect(paths([file('Emma 1.mp3', null, 300), file('Emma 2.mp3', null, 310)])).toHaveLength(1);
    expect(paths([file('01 Start.mp3', 'Emma', 300), file('02 End.mp3', 'Emma', 310)])).toHaveLength(1);
  });

  it('goes by the titles of M4Bs that are only numbered', () => {
    const potter = [file('Harry Potter 1.m4b', null, 500, "Philosopher's Stone"), file('Harry Potter 2.m4b', null, 560, 'Chamber of Secrets')];
    expect(paths(potter)).toHaveLength(2);
    expect(paths([file('1984.m4b', null, 600), file('2001.m4b', null, 500)])).toHaveLength(2);
    expect(paths([1, 2, 3].map((n) => file(`Bobiverse ${n}.m4b`, 'Bobiverse', 500 + n * 9, ['Legion', 'For We', 'All These'][n - 1])))).toHaveLength(
      3,
    );
    expect(paths([1, 2].map((n) => file(`Dune ${n}.m4b`, 'Dune', 500 + n * 9, `Dune, Part ${n}`)))).toHaveLength(1);
  });

  it('knows the same recording by its length, but for a moment', () => {
    const twice = [file('Path_ep5.m4b', 'The Simple Path', 396), { ...file('Path_ep6.m4b', 'The Simple Path'), seconds: 396 * 60 + 1 }];
    expect(paths(twice)).toHaveLength(2);
  });

  it('joins short M4A chapters without an album, and a long one among them', () => {
    expect(paths([file('01 Intro.m4a', null, 20), file('02 The Scar.m4a', null, 22), file('03 The Portkey.m4a', null, 21)])).toHaveLength(1);
    expect(paths([file('01 A.m4b', 'Goblet', 40), file('02 B.m4b', 'Goblet', 125), file('03 C.m4b', 'Goblet', 30)])).toHaveLength(1);
  });

  it('does not take files that lie loose for one book', () => {
    const loose = [
      file('Alpha 1.mp3', 'Alpha'),
      file('Alpha 2.mp3', 'Alpha'),
      file('Koshkin dom - 1.mp3'),
      file('Koshkin dom - 2.mp3'),
      file('Lisa.mp3'),
    ];
    expect(paths(loose, true).map((book) => book.length)).toEqual([2, 2, 1]);
  });

  it.each([
    ['Dune, Part One', 'Dune, Part Two'],
    ['Dune I', 'Dune II'],
    ['Дюна. Часть первая', 'Дюна. Часть вторая'],
    ['Dune', null],
  ])('joins the parts of an M4B that are called %s and %s', (one, other) => {
    expect(paths([file('Dune - Part 1.m4b', 'Dune', 500, one), file('Dune - Part 2.m4b', 'Dune', 520, other)])).toHaveLength(1);
  });

  it('keeps long parts of an MP3 together when some lack their tags', () => {
    expect(paths([file('Emma 1.mp3', 'Emma', 300), file('Emma 2.mp3', 'Emma', 310), file('Emma 3.mp3', null, 305)])).toHaveLength(1);
    expect(paths([file('01 Volume One.mp3', null, 300), file('02 Volume Two.mp3', null, 310)])).toHaveLength(1);
    expect(paths([file('01 Emma.mp3', null, 300), file('02 Persuasion.mp3', null, 310)])).toHaveLength(2);
  });

  it('keeps the volumes of a series apart', () => {
    const [one, two] = ['Overlord, Vol. 1', 'Overlord, Vol. 2'];
    for (const loose of [true, false]) {
      expect(paths([file(`${one}.m4b`, one, 560, one), file(`${two}.m4b`, two, 610, two)], loose)).toHaveLength(2);
      expect(paths([file(`${one}.m4b`, null, 560), file(`${two}.m4b`, null, 610)], loose)).toHaveLength(2);
      expect(paths([file(`${one}.m4b`, 'Overlord', 560, one), file(`${two}.m4b`, 'Overlord', 610, two)], loose)).toHaveLength(2);
      expect(paths([file('Overlord 1.mp3', one, 560), file('Overlord 2.mp3', two, 610)], loose)).toHaveLength(2);
    }
    expect(paths([file(`${one}.mp3`, null, 560), file(`${two}.mp3`, null, 610)], true)).toHaveLength(2);
    const chapters = [1, 2].flatMap((volume) => [1, 2].map((n) => file(`Overlord v${volume} - 0${n}.mp3`, volume === 1 ? one : two, 30)));
    expect(paths(chapters, true).map((book) => book.length)).toEqual([2, 2]);
  });

  it('does not join loose M4Bs over a number in their names', () => {
    expect(paths([file('12 Angry Men.m4b', null, 118), file('3 Little Pigs.m4b', null, 10)], true)).toHaveLength(2);
  });

  it('has a book wait only for a file that may be its own', () => {
    const waits = (path: string, book: string, minutes: number, loose: boolean) => mayBelong(path, [file(book, 'Any', minutes)], loose);
    expect(waits('Dune - Part 2.mp4', 'Dune - Part 1.m4b', 500, true)).toBe(true);
    expect(waits('02 - Storm.mp3', '01 - Intro.mp3', 20, true)).toBe(true);
    expect(waits('x/Storm.mp3', 'x/Intro.mp3', 20, false)).toBe(true);
    expect(waits('x/Maple.m4b', 'x/Birch.m4b', 500, false)).toBe(false);
    expect(waits('Maple.mp3', 'Birch.mp3', 20, true)).toBe(false);
  });

  it.each([true, false])('joins the files of one volume, whatever their length, loose: %s', (loose) => {
    const [name, album] = ['Война и мир. Том 1', 'Война и мир'];
    const files = (format: string, of: string | null) => [90, 125, 80].map((minutes, n) => file(`${name} - 0${n + 1}.${format}`, of, minutes));
    for (const of of [name, null]) expect(paths(files('m4b', of), loose)).toHaveLength(1);
    expect(paths(files('mp3', null), loose)).toHaveLength(1);
    expect(paths([file('Война и мир 1.m4b', album, 500, name), file('Война и мир 2.m4b', album, 520)], loose)).toHaveLength(1);
    expect(paths([file('Dune - Part One.m4b', 'Dune', 500), file('Dune - Part Two.m4b', 'Dune', 520)], loose)).toHaveLength(1);
  });

  it.each([
    ['Emma - 01 - Hartfield.mp3', 'Emma - 02 - Highbury.mp3'],
    ['Emma - Volume One.mp3', 'Emma - Volume Two.mp3'],
    ['Emma Chapter One.mp3', 'Emma Chapter Two.mp3'],
    ['Emma 1001.mp3', 'Emma 1002.mp3'],
    ['Emma - A.m4b', 'Emma - B.m4b'],
  ])('has %s wait for %s', (one, other) => {
    expect(mayBelong(other, [file(one, 'Emma', 300)], true)).toBe(true);
  });

  it.each([
    [560, 610, 90],
    [110, 130, 125],
  ])('keeps volumes apart although one is short: %s, %s and %s minutes', (...minutes) => {
    for (const [format, album] of [
      ['m4b', null],
      ['m4b', 'Overlord'],
      ['mp3', null],
    ] as const) {
      const volumes = minutes.map((each, n) => file(`Overlord, Vol. ${n + 1}.${format}`, album, each));
      expect(paths(volumes, true)).toHaveLength(3);
    }
  });

  it.each([
    ['Jane Austen - Emma - Volume One.mp3', 'Jane Austen - Emma - Volume Two.mp3', 'Emma'],
    ['Лев Толстой - Воскресение - Книга первая.mp3', 'Лев Толстой - Воскресение - Книга вторая.mp3', 'Воскресение'],
    ['Emma - Volume One.mp3', 'Emma - Volume Two.mp3', 'Emma (Unabridged)'],
  ])('has %s wait for %s', (one, other, album) => {
    for (const loose of [true, false]) expect(mayBelong(other, [file(one, album, 300)], loose)).toBe(true);
  });

  it('waits for the other part when the album names one', () => {
    const one = file('Long Story Part One - Beginning.mp3', 'Long Story, Part One', 300);
    expect(mayBelong('Long Story Part Two - End.mp3', [one], true)).toBe(true);
  });

  it('waits for no book that only has the letters of its name', () => {
    expect(mayBelong('Items.mp3', [file('It.mp3', 'It', 300)], true)).toBe(false);
  });
});
