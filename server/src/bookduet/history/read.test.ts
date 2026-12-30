import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { problemOf, zipOf } from '../../../test/bookduet/history-files';
import { found, type FoundPast, type FoundSitting } from './files/found';
import { readAnyTable, readHistory } from './read';

// The tables have the columns and the values of real ones; the reading in them is made up. The app's tests of its
// readers expect the same of the same tables.

let folder: string;
beforeEach(async () => (folder = await mkdtemp(join(tmpdir(), 'history-'))));
afterEach(() => rm(folder, { recursive: true }));

const read = async (content: string | Buffer, name = 'a.csv') => {
  const at = join(folder, 'file');
  await writeFile(at, content);
  return readHistory(at, name, folder);
};
const historiesIn = async (content: string | Buffer, name?: string) => {
  const inFile = await read(content, name);
  if ('table' in inFile) throw new Error('No history');
  return inFile.histories;
};
/** The books of the only history in these files. */
const booksIn = async (format: string, files: Record<string, string | Buffer>) => {
  const [history, ...others] = await historiesIn(await zipOf(files), 'All.zip');
  expect([history.format, others]).toEqual([format, []]);
  return history.books;
};
const onlyIn = async (files: Record<string, string>) => {
  const books = await booksIn('kindle', files);
  expect(books).toHaveLength(1);
  return books[0];
};
const theirs = (path: string) => readFile(join(__dirname, '../../../../android/bookduet/history', path));

describe('Goodreads', () => {
  it('has the books of its export', async () => {
    const [{ format, buys, books }] = await historiesIn(await theirs('goodreads/src/test/resources/goodreads.csv'));
    expect([format, buys]).toEqual(['goodreads', false]);
    expect(books).toEqual<FoundPast[]>([
      found({
        ...{ title: 'Gideon the Ninth', author: 'Tamsyn Muir', isbn: '9781250313195', series: 'The Locked Tomb', finishedOn: '2025-05-03' },
        ...{ stars: 4, kinds: [''] },
      }),
      found({ title: 'Мастер и Маргарита', author: 'Михаил Булгаков', finished: true, kinds: ['classics', 'favourites'] }),
      found({ title: 'The Gruffalo', author: 'Julia Donaldson', finished: true, kinds: ['childrens books'] }),
      found({ title: 'Emma', author: 'Jane Austen', opened: true, kinds: ['currently reading'] }),
      found({ title: 'Dune', author: 'Frank Herbert', kinds: ['to read'] }),
      found({ title: 'Ulysses', author: 'James Joyce', opened: true, stars: 2.5, kinds: ['gave up'] }),
    ]);
  });
});

describe('StoryGraph', () => {
  it('has the books of its export', async () => {
    const [{ format, books }] = await historiesIn(await theirs('storygraph/src/test/resources/storygraph.csv'));
    expect(format).toBe('storygraph');
    expect(books).toEqual<FoundPast[]>([
      found({
        ...{ title: 'Always Coming Home', author: 'Ursula K. Le Guin', isbn: '9780520227354', startedOn: '2025-04-21', finishedOn: '2025-05-03' },
        ...{ stars: 4.25, kinds: [''] },
      }),
      found({ title: 'Белая гвардия', author: 'Михаил Булгаков', opened: true, kinds: ['classics'] }),
      found({ title: 'Dune', author: 'Frank Herbert', kinds: [''] }),
      found({ title: 'Ulysses', author: 'James Joyce', startedOn: '2022-01-01', opened: true, stars: 1, kinds: [''] }),
    ]);
  });
});

describe('LiveLib', () => {
  it('has the books of livelib-exporter', async () => {
    const [{ format, books }] = await historiesIn(await theirs('livelib/src/test/resources/exporter.csv'));
    expect(format).toBe('livelib');
    expect(books).toEqual<FoundPast[]>([
      found({ title: 'Белая гвардия', author: 'Михаил Булгаков', finishedOn: '2025-05-03', stars: 4.5 }),
      found({ title: 'Двенадцать стульев', author: 'Илья Ильф', finished: true }),
    ]);
  });

  it('has the books of LivelibExport', async () => {
    const [{ books }] = await historiesIn(await theirs('livelib/src/test/resources/export.csv'));
    expect(books.map(({ title, stars, isbn }) => [title, stars, isbn])).toEqual([
      ['Белая гвардия', 5, '9785170832194'],
      ['Ампир В', null, null],
    ]);
  });
});

const audibleLibrary = [
  'ASIN,Title,Subtitle,Authors,Narrators,Is Finished,Product Name,Length in Minutes,Purchase Date,Language,Book Series Info',
  'B00AAAAAA1,Жизнь Пи,,"Янн Мартел, Someone Else",Илья Прудовский,No,Жизнь Пи (Unabridged),600,2020-01-01,russian,',
  'B00AAAAAA2,The Fellowship of the Ring,,J.R.R. Tolkien,Rob Inglis,Yes,The Fellowship (Unabridged),1140,2020-01-01,english,"asin:B00X,title:The Lord of the Rings"',
  'B00AAAAAA3,Emma,,Jane Austen,Emma Thompson,No,Emma (Unabridged),900,2020-01-01,english,',
  'B00AAAAAA4,A greeting,,Audible,,No,A greeting,1,2020-01-01,english,',
].join('\n');

describe('Audible', () => {
  const heard = (asin: string, name: string, from: number, to: number, day: string, type = 'FullTitle') =>
    `${asin},3.1,true,${type},36000000,,Streaming,${day},${to * 60_000},${(to - from) * 60_000},Online,Europe/London,1.0,${name},${day},${from * 60_000},Audible`;
  const listening = [
    'ASIN,App Version,Asin Owned,Audio Type,Book Length Milliseconds,Bookmark,Delivery Type,End Date,End Position Milliseconds,Event Duration Milliseconds,Listening Mode,Local Timezone,Narration Speed,Product Name,Start Date,Start Position Milliseconds,Store',
    heard('B00AAAAAA1', 'Жизнь Пи (Unabridged)', 0, 300, '2025-04-21'),
    heard('B00AAAAAA1', 'Жизнь Пи (Unabridged) Part 1', 0, 300, '2025-04-21'),
    heard('B00AAAAAA1', 'Жизнь Пи (Unabridged)', 300, 590, '2025-05-03'),
    heard('B00AAAAAA5', 'Dracula (Unabridged)', 0, 20, '2025-05-03'),
    heard('B00AAAAAA6', 'Only a sample', 0, 4, '2025-05-03', 'CatalogSample'),
  ].join('\n');

  it('has the library and the listening of one file', async () => {
    const books = await booksIn('audible', {
      'Audible.Library/Library.csv': audibleLibrary,
      'Your Audible Listening/Listening History.csv': listening,
    });
    const kinds = [''];
    expect(books).toEqual<FoundPast[]>([
      found({ title: 'Жизнь Пи', author: 'Янн Мартел', startedOn: '2025-04-21', finishedOn: '2025-05-03', finished: true, minutes: 590, kinds }),
      found({ title: 'The Fellowship of the Ring', author: 'J.R.R. Tolkien', series: 'The Lord of the Rings', finished: true, kinds }),
      found({ title: 'Emma', author: 'Jane Austen', kinds }),
      found({ title: 'Dracula', author: '', startedOn: '2025-05-03', opened: true, minutes: 20 }),
    ]);
  });

  it('has the older tables too', async () => {
    const old =
      'asin,title,authors,is_finished,purchase_date,length_in_minutes\nB00AAAAAA2,The Fellowship of the Ring,J.R.R. Tolkien,true,2020-01-01,1140\n';
    const [book] = await booksIn('audible', { 'AudibleLibraryItemFactoryService/datasets/Library/Library.csv': old });
    expect(book.finished).toBe(true);
  });
});

describe('Kindle', () => {
  const sessionColumns =
    '\uFEFFstart_timestamp,end_timestamp,ASIN,purchased_marketplace,preferred_marketplace,device_family,device_serial_number,device_software_version,content_type,total_reading_millis,number_of_page_flips\n';
  const sessions = `${sessionColumns}2025-04-21T20:00:00Z,2025-04-21T20:30:00Z,B00AAAAAA1,A1F83G8C2ARO7P,A1F83G8C2ARO7P,E-reader,X,5.16,EBOK,1800000,40
2025-05-03T20:00:00Z,2025-05-03T21:00:00Z,B00AAAAAA1,A1F83G8C2ARO7P,A1F83G8C2ARO7P,E-reader,X,5.16,EBOK,3600000,90
Not Available,2025-05-03T21:00:00Z,B00AAAAAA2,,,E-reader,X,5.16,EBOK,20000,1
`;
  const insightColumns = 'ASIN,end_time,personal_document_id,product_name,reading_marketplace,start_time,total_reading_milliseconds\n';
  const insights = `${insightColumns}B00AAAAAA1,2025-05-03T21:00:00Z,,Белая гвардия (Russian Edition),UK,2025-05-03T20:00:00Z,3600000\n`;
  const completedColumns = 'asin_date_and_content_type,personal_document_id,product_name\n';
  const authorColumns = '"Product Name","ASIN","Author Name"\n';
  const indexColumns = 'ASIN,Product Name,Sortable Author Name,Series Title,Series Author,Ownership Type,Marketplace\n';
  const right = (ASIN: string, name: string, originType: string, resourceType = 'KindleEBook') =>
    JSON.stringify({
      rights: [{ rightType: 'Download', rightStatus: 'Active', acquiredDate: '2020-01-01T10:00:00Z', origin: { originType } }],
      resource: { ASIN, 'Product Name': name, resourceType },
    });
  const whole = {
    'Kindle.Devices.ReadingSession/Kindle.Devices.ReadingSession.csv': sessions,
    'Kindle.reading-insights/Kindle.reading-insights-sessions_with_adjustments.csv': insights,
    'Kindle.UserUniqueTitlesCompleted.csv': `${completedColumns}B00AAAAAA1_2025-05-03_EBOK_MANUAL,,Белая гвардия (Russian Edition)\n`,
    'Kindle.UnifiedLibraryIndex/datasets/x.CustomerAuthorNameRelationship/x.1.csv': `${authorColumns}"Белая гвардия (Russian Edition)","B00AAAAAA1","Михаил Булгаков"\n`,
    'Kindle.UnifiedLibraryIndex/datasets/x.CustomerRelationshipIndex/x_v1.csv': `${indexColumns}B00AAAAAA3,"The Left Hand of Darkness (Hainish Cycle Book 4)","Le Guin, Ursula K.",Hainish Cycle,,Purchase,UK\n`,
    'Kindle.UnifiedLibraryIndex/datasets/x.CustomerGenres/x.csv': "ASIN,Product Name,Genre\nB00AAAAAA4,The Gruffalo,Children's eBooks\n",
    'Digital.Content.Ownership/Digital.Content.Ownership.1.json': right('B00AAAAAA2', 'Emma', 'Purchase'),
    'Digital.Content.Ownership/2.json': right('B00AAAAAA4', 'The Gruffalo', 'Purchase'),
    'Digital.Content.Ownership/3.json': right('B00AAAAAA5', 'Oxford Dictionary of English', 'KindleDictionary'),
    'Digital.Content.Ownership/4.json': right('B00AAAAAA6', 'Borrowed, never opened', 'KindleUnlimited'),
    'Digital.Content.Ownership/5.json': right('B00AAAAAA7', 'A song', 'Purchase', 'DigitalMusic'),
    'Digital.Content.Ownership/6.json': '{"rights":[{',
    'readme.pdf': '%PDF',
  };
  const sat = (from: string, to: string, minutes: number, heard = false): FoundSitting => ({
    ...{ startedAt: Date.parse(from), endedAt: Date.parse(to), millis: minutes * 60_000, heard },
  });
  const guard = found({
    ...{ title: 'Белая гвардия', author: 'Михаил Булгаков', startedOn: '2025-04-21', finishedOn: '2025-05-03', minutes: 90 },
    sittings: [sat('2025-04-21T20:00:00Z', '2025-04-21T20:30:00Z', 30), sat('2025-05-03T20:00:00Z', '2025-05-03T21:00:00Z', 60)],
  });
  /** A row of the sessions, in January 2026. */
  const session = (asin: string, from: string, to: string, minutes: number, pages = 9) =>
    `2026-01-${from}:00Z,2026-01-${to}:00Z,${asin},,,E-reader,X,5.16,EBOK,${minutes * 60_000},${pages}\n`;
  const january = (from: string, to: string, minutes: number, heard = false) => sat(`2026-01-${from}:00Z`, `2026-01-${to}:00Z`, minutes, heard);
  const emma = `${authorColumns}Emma,B00AAAAAA1,Jane Austen\n`;

  it('puts the library together from many tables', async () => {
    const books = await booksIn('kindle', whole);
    expect(books).toHaveLength(4);
    expect(books).toEqual(
      expect.arrayContaining([
        guard,
        found({ title: 'Emma', author: '' }),
        found({ title: 'The Left Hand of Darkness', author: 'Ursula K. Le Guin', series: 'Hainish Cycle' }),
        found({ title: 'The Gruffalo', author: '', genres: ["Children's eBooks"] }),
      ]),
    );
  });

  it('is read also when its parts are zips of their own', async () => {
    const parts: Record<string, Buffer> = {};
    for (const [path, content] of Object.entries(whole)) parts[`${path.replaceAll('/', '-')}.zip`] = await zipOf({ [path]: content });
    expect(await booksIn('kindle', parts)).toContainEqual(guard);
  });

  it('counts each stretch of reading once, and those with a short break between them as one', async () => {
    const book = await onlyIn({
      // The same evening as the device has it, and a morning on the phone that no device wrote down.
      'a.csv': `${insightColumns}B00AAAAAA1,2026-01-10T20:31:00Z,,Emma,UK,2026-01-10T20:01:00Z,1800000
B00AAAAAA1,2026-01-11T08:20:00Z,,Emma,UK,2026-01-11T08:00:00Z,1200000\n`,
      'b.csv':
        sessionColumns +
        session('B00AAAAAA1', '10T20:00', '10T20:30', 30) +
        session('B00AAAAAA1', '10T20:35', '10T20:45', 10) +
        session('B00AAAAAA1', '10T22:00', '10T22:05', 5),
    });
    expect(book.minutes).toBe(65);
    expect(book.sittings).toEqual([january('10T20:00', '10T20:45', 40), january('10T22:00', '10T22:05', 5), january('11T08:00', '11T08:20', 20)]);
  });

  it('knows that a book left open on a computer all day is not read all day', async () => {
    const book = await onlyIn({
      'names.csv': emma,
      'a.csv': sessionColumns + session('B00AAAAAA1', '10T09:00', '10T19:00', 600, 1) + session('B00AAAAAA1', '11T20:00', '11T22:00', 120, 90),
      // Kindle's own statistics take it for ten hours.
      'b.csv': `${insightColumns}B00AAAAAA1,2026-01-10T19:00:00Z,,Emma,UK,2026-01-10T09:00:00Z,36000000\n`,
    });
    expect(book.sittings).toEqual([january('10T09:00', '10T09:30', 30), january('11T20:00', '11T22:00', 120)]);
  });

  it('leaves out rows that are there twice or cannot be true', async () => {
    const good = session('B00AAAAAA1', '10T20:00', '10T20:30', 30);
    const row = (from: string, to: string, millis: string) => `${from},${to},B00AAAAAA1,,,E-reader,X,5.16,EBOK,${millis},900\n`;
    const book = await onlyIn({
      'names.csv': emma,
      'a.csv':
        sessionColumns +
        good +
        good +
        row('1970-01-01T00:00:00Z', '1970-01-01T01:00:00Z', '3600000') +
        row('+999999999-01-01T00:00:00Z', '+999999999-01-01T01:00:00Z', '3600000') +
        row('2026-01-12T20:00:00Z', '2026-01-12T20:10:00Z', '9000000000') +
        row('2026-01-13T20:00:00Z', '2026-01-13T20:10:00Z', '-5') +
        row('2026-01-14T20:00:00Z', '2026-01-14T19:00:00Z', '600000'),
    });
    expect(book.sittings).toEqual([january('10T20:00', '10T20:30', 30), january('14T20:00', '14T20:10', 10)]);
  });

  it('takes what goes on for more than a day for several sittings', async () => {
    const rows = session('B00AAAAAA1', '10T21:00', '11T20:55', 40, 90) + session('B00AAAAAA1', '11T21:00', '11T21:40', 40);
    const book = await onlyIn({ 'names.csv': emma, 'a.csv': sessionColumns + rows });
    expect(book.sittings.map(({ millis }) => millis)).toEqual([2_400_000, 2_400_000]);
  });

  it('counts what was heard where it was not read along', async () => {
    const row = (at: string, asin: string, action: string, seconds: string) =>
      `2026-01-${at}:00Z,,GB,Phone,${asin},Reader,${action},Dark,${seconds}\n`;
    const book = await onlyIn({
      'names.csv': emma,
      'a.csv': sessionColumns + session('B00AAAAAA1', '10T20:00', '10T20:30', 30),
      // Only the start names the book.
      'b.csv':
        'created_timestamp,preferred_marketplace,country_of_residence,device_family,ASIN,audible_immersion_reading_context,audible_immersion_reading_action,book_reading_mode,narration_duration_in_seconds\n' +
        row('10T21:00', 'Not Available', 'narration', '3600') +
        row('10T19:59', 'B00AAAAAA1', 'play', 'Not Available') +
        row('12T21:00', 'Not Available', 'narration', '3600'),
    });
    expect(book.sittings).toHaveLength(2);
    expect(book.sittings).toEqual(expect.arrayContaining([january('10T20:00', '10T20:30', 30), january('10T20:00', '10T21:00', 30, true)]));
    expect(book.minutes).toBe(60);
  });

  it('knows a book for finished when it was marked, or when the reader went on to the next one', async () => {
    const name = (asin: string, title: string, author = 'A Writer') => `${title},${asin},${author}\n`;
    const books = await booksIn('kindle', {
      'names.csv':
        authorColumns +
        name('B1', 'Ship One (Ships Book 1)') +
        name('B2', 'Ship Two (Ships Book 2)', 'Not Available') +
        name('B3', 'Ship Three (Ships Book Three)') +
        name('B4', 'Ship Four (Ships Book 4)') +
        name('B5', 'Other') +
        name('B6', 'Looked at (Ships Book 9)') +
        name('B7', 'Ship Ten (Ships Book 10)'),
      'sessions.csv':
        sessionColumns +
        session('B1', '01T20:00', '01T21:00', 60) +
        session('B2', '03T20:00', '03T21:00', 60) +
        session('B2', '20T20:00', '20T20:30', 30) +
        session('B3', '05T20:00', '05T21:00', 60) +
        session('B4', '06T20:00', '06T20:05', 5) +
        session('B5', '07T20:00', '07T21:00', 60) +
        session('B6', '08T20:00', '08T20:05', 5) +
        session('B7', '09T20:00', '09T21:00', 60),
      'completed.csv': `${completedColumns}B1_2026-01-02_EBOK_MANUAL,,Ship One (Ships Book 1)\n`,
      // A list of how the library was shown, with the days it was looked at.
      'shown.csv':
        'created_timestamp,country,preferred_marketplace,device_family,active_ASIN,books_series_count,max_books_series_size,books_series_grouping_setting\n2026-01-08T20:00:00Z,GB,UK,Phone,B5,3,4,On\n',
      'auto.csv':
        'created_timestamp,country,preferred_marketplace,device_family,active_ASIN,content_type,file_auto_marked_as_read\n2026-01-09T21:00:00Z,GB,UK,Phone,Not Available,EBOK,B7\n',
    });
    expect(Object.fromEntries(books.map(({ title, finishedOn }) => [title, finishedOn]))).toEqual({
      ...{ 'Ship One': '2026-01-02', 'Ship Two': '2026-01-05', 'Ship Three': null, 'Ship Four': null, Other: null, 'Looked at': null },
      'Ship Ten': '2026-01-09',
    });
    expect(new Set(books.map(({ series }) => series))).toEqual(new Set(['Ships', null]));
    expect(new Set(books.map(({ author }) => author))).toEqual(new Set(['A Writer']));
  });

  it('has whole and clean names of books and series', async () => {
    const book = await onlyIn({
      'a.csv': `${authorColumns}The Fellowship of the Ring and of all the re,B00AAAAAA3,\n`,
      'b.csv': `${indexColumns}B00AAAAAA3,The Fellowship of the Ring and of all the rest,"Tolkien, J. R. R.","Lord of the Rings, The B0D6W6C3SM",,Purchase,UK\n`,
    });
    expect(book).toMatchObject({
      ...{ title: 'The Fellowship of the Ring and of all the rest', author: 'J. R. R. Tolkien', series: 'The Lord of the Rings' },
    });
  });

  it('may be one table alone', async () => {
    const [{ format, books }] = await historiesIn(insights, 'sessions.csv');
    expect([format, books.length, books[0].title, books[0].minutes]).toEqual(['kindle', 1, 'Белая гвардия', 60]);
  });

  it('may be the clippings of a device in Russian, German and English', async () => {
    const text = `\uFEFFБелая гвардия (Russian Edition) (Булгаков, Михаил Афанасьевич)\r
– Ваш выделенный отрывок в месте 1122–1126 | Добавлено: суббота, 3 мая 2025 г. в 15:54:52\r
\r
Велик был год и страшен год.\r
==========\r
\uFEFFБелая гвардия (Russian Edition) (Булгаков, Михаил Афанасьевич)\r
– Ваша заметка в месте 1126 | Добавлено: суббота, 3 мая 2025 г. в 15:55:52\r
\r
Начало\r
==========\r
Emma (Jane Austen)\r
- Ihr Lesezeichen auf Seite 3 | Hinzugefügt am Samstag, 3. Mai 2025 um 21:14:05\r
\r
\r
==========\r
Dune (Dune Chronicles Book 1) (Herbert, Frank)\r
- Your Highlight on page 1 | Added on Saturday, May 3, 2025 9:14:05 PM\r
\r
A beginning.\r
==========\r
`;
    const on = '2025-05-03';
    const [{ format, books }] = await historiesIn(text, 'My Clippings.txt');
    expect(format).toBe('kindle');
    expect(books).toEqual<FoundPast[]>([
      found({
        ...{ title: 'Белая гвардия', author: 'Михаил Афанасьевич Булгаков', startedOn: on, opened: true },
        notes: [
          { text: 'Велик был год и страшен год.', note: null, on },
          { text: null, note: 'Начало', on },
        ],
      }),
      found({ title: 'Emma', author: 'Jane Austen', startedOn: on, opened: true }),
      found({
        ...{ title: 'Dune', author: 'Frank Herbert', series: 'Dune Chronicles', startedOn: on, opened: true },
        notes: [{ text: 'A beginning.', note: null, on }],
      }),
    ]);
  });

  it('is not spoiled by a file made to harm', async () => {
    expect(await booksIn('kindle', { 'Digital.Content.Ownership/0.json': '['.repeat(1_000_000), ...whole })).toContainEqual(guard);
    expect(await problemOf(read(`Emma (Jane Austen)${'a'.repeat(5_000_000)}`, 'a.txt'))).toBe('not-a-history');
    const clip = `Emma (Jane Austen)\n- Your Highlight | Added on 3 May 2025\n\n${'a'.repeat(5_000_000)}\n==========\n`;
    const [{ books }] = await historiesIn(clip, 'a.txt');
    expect(books[0].notes[0].text).toHaveLength(20_000);
  });

  it('comes apart from Audible in the file with everything of Amazon, the larger first', async () => {
    const histories = await historiesIn(await zipOf({ 'Audible.Library/Library.csv': audibleLibrary, ...whole }), 'All.zip');
    expect(histories.map(({ format, books }) => [format, books.length])).toEqual([
      ['kindle', 4],
      ['audible', 3],
    ]);
  });
});

describe('Any table', () => {
  const books = 'Name;Writer;Stars;Date\nDracula;Bram Stoker;8;03/05/2025\nЧайка;Чехов;4;13/05/2025\nEmma;;;';
  const nothing = { title: 0, author: null, stars: null, outOf: 5, finished: null, dayFirst: true, isbn: null };
  const lookAt = async (text: string) => {
    const inFile = await read(text);
    if ('histories' in inFile) throw new Error('A history');
    return inFile.table;
  };

  it('is looked at for which column is what', async () => {
    expect(await lookAt(books)).toEqual({
      ...{ columns: ['Name', 'Writer', 'Stars', 'Date'], rows: 3, first: ['Dracula', 'Bram Stoker', '8', '03/05/2025'] },
      guess: { title: 0, author: 1, stars: 2, outOf: 10, finished: 3, dayFirst: true, isbn: null },
      ...{ scales: { 2: [10, 100] }, eitherOrder: [] },
    });
  });

  it('is read as the reader says', async () => {
    const at = join(folder, 'mine.csv');
    await writeFile(at, books);
    expect(await readAnyTable(at, folder, { ...nothing, author: 1, stars: 2, outOf: 10, finished: 3 })).toEqual<FoundPast[]>([
      found({ title: 'Dracula', author: 'Bram Stoker', finishedOn: '2025-05-03', stars: 4 }),
      found({ title: 'Чайка', author: 'Чехов', finishedOn: '2025-05-13', stars: 2 }),
      found({ title: 'Emma', author: '', finished: true }),
    ]);
    const others = await readAnyTable(at, folder, { ...nothing, title: 1 });
    expect(others.map(({ title }) => title)).toEqual(['Bram Stoker', 'Чехов']);
    expect(await problemOf(readAnyTable(at, folder, { ...nothing, title: 9 }))).toBe('empty');
  });

  it('asks for the order of days only when both are possible', async () => {
    expect((await lookAt('Title,Date read\nEmma,3/5/2025\n')).eitherOrder).toEqual([1]);
    expect((await lookAt('Title,Date read\nEmma,3.5.2025\n')).eitherOrder).toEqual([]);
    expect((await lookAt('Title,Date read\nEmma,5/13/2025\n')).guess.dayFirst).toBe(false);
  });

  it('is guessed in Russian, and without any name we know', async () => {
    const russian = await lookAt('Автор,Название,Моя оценка,Дата прочтения\nЧехов,Чайка,5,3 мая 2025');
    expect(russian.guess).toEqual({ title: 1, author: 0, stars: 2, outOf: 5, finished: 3, dayFirst: true, isbn: null });
    expect((await lookAt('№,Что\n1,Чайка')).guess).toEqual({ ...nothing, title: 1 });
  });

  it('needs a row, and has to be the file itself', async () => {
    for (const text of ['Title,Author', '', 'Once upon a time']) expect(await problemOf(read(text))).toBe('not-a-history');
    expect(await problemOf(read(await zipOf({ 'a.csv': books })))).toBe('not-a-history');
    const none = 'Title,Author,Exclusive Shelf\n,,\n,x,read';
    expect(await problemOf(read(none))).toBe('empty');
  });
});
