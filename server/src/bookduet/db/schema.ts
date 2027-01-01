import type { BookMark, DropHow, DropReason, HomeArrangement, Liking } from '@bookorbit/types';
import { sql } from 'drizzle-orm';
import {
  bigint,
  boolean,
  date,
  doublePrecision,
  index,
  integer,
  jsonb,
  pgSchema,
  primaryKey,
  real,
  serial,
  smallint,
  text,
  timestamp,
  uniqueIndex,
} from 'drizzle-orm/pg-core';

import { bytea } from '../../db/schema/columns';

// BookDuet's own tables, in a schema of their own. After a change: `pnpm exec drizzle-kit generate --config src/bookduet/db/drizzle.config.ts --name <what>`.
// Not called just "bookduet": Postgres looks in a schema with the name of the database user before BookOrbit's.
export const bookduet = pgSchema('bookduet_own');

const at = (name: string) => timestamp(name, { withTimezone: true });
const words = (name: string) =>
  text(name)
    .array()
    .notNull()
    .default(sql`'{}'::text[]`);

export const authors = bookduet.table('authors', {
  id: serial('id').primaryKey(),
  name: text('name').notNull(),
});

/** Every way an author's name is written, in any script, by its key. */
export const authorNames = bookduet.table(
  'author_names',
  {
    key: text('key').primaryKey(),
    authorId: integer('author_id')
      .notNull()
      .references(() => authors.id, { onDelete: 'cascade' }),
    name: text('name').notNull(),
    /** Its consonants, to find it when it is misspelt. */
    sound: text('sound').notNull(),
  },
  (t) => [index('author_names_author_idx').on(t.authorId), index('author_names_sound_idx').on(t.sound)],
);

/** One book, whatever the edition or the language. Its key, `w` and the id, stays for good. */
export const works = bookduet.table(
  'works',
  {
    id: serial('id').primaryKey(),
    /** The work this turned out to be. Its key keeps working. */
    sameAs: integer('same_as'),
    /** Whether a site knows it. Otherwise it is only what a reader's file says. */
    known: boolean('known').notNull().default(false),
    title: text('title').notNull(),
    author: text('author').notNull(),
    authorId: integer('author_id').references(() => authors.id, { onDelete: 'set null' }),
    language: text('language'),
    /** Every language it can be read in, as far as known. */
    languages: words('languages'),
    year: integer('year'),
    /** The name of its series, by language. */
    series: jsonb('series').$type<Record<string, string>>().notNull().default({}),
    seriesKeys: words('series_keys'),
    number: real('number'),
    genres: words('genres'),
    /** What it is about, by language. */
    texts: jsonb('texts').$type<Record<string, string>>().notNull().default({}),
    pages: integer('pages'),
    cover: text('cover'),
    audio: boolean('audio').notNull().default(false),
    minutes: integer('minutes'),
    alike: integer('alike').array(),
  },
  (t) => [
    index('works_author_idx').on(t.authorId),
    index('works_series_idx').using('gin', t.seriesKeys),
    index('works_genres_idx').using('gin', t.genres),
    index('works_same_idx').on(t.sameAs),
  ],
);

/** Every title a work goes by. */
export const workNames = bookduet.table(
  'work_names',
  {
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    key: text('key').notNull(),
    title: text('title').notNull(),
    author: text('author').notNull(),
    language: text('language'),
  },
  (t) => [
    primaryKey({ columns: [t.workId, t.key] }),
    index('work_names_key_idx').on(t.key),
    index('work_names_search_idx').using('gin', t.key.op('gin_trgm_ops')),
  ],
);

export const isbns = bookduet.table(
  'isbns',
  {
    isbn: text('isbn').primaryKey(),
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
  },
  (t) => [index('isbns_work_idx').on(t.workId)],
);

/** What each site calls a work. */
export const workIds = bookduet.table(
  'work_ids',
  {
    source: text('source').notNull(),
    id: text('id').notNull(),
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
  },
  (t) => [primaryKey({ columns: [t.source, t.id] }), index('work_ids_work_idx').on(t.workId)],
);

/** What one site says about one work, in the site's own numbers. */
export const facts = bookduet.table(
  'facts',
  {
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    source: text('source').notNull(),
    /** Empty for a site that is the same everywhere. */
    country: text('country').notNull().default(''),
    value: real('value'),
    outOf: smallint('out_of'),
    ratings: integer('ratings').notNull().default(0),
    readers: integer('readers'),
    address: text('address'),
    /** Which of the site's entries of the book the ratings are of. */
    entry: text('entry'),
    /** 0 from a search or a list, 1 when asked for this book, 2 when it was asked for all it knows. */
    depth: smallint('depth').notNull(),
    at: at('at').notNull().defaultNow(),
  },
  (t) => [primaryKey({ columns: [t.workId, t.source, t.country] }), index('facts_source_idx').on(t.source, t.country)],
);

export const narrations = bookduet.table(
  'narrations',
  {
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    source: text('source').notNull(),
    country: text('country').notNull().default(''),
    /** The recording, as the site calls it. */
    id: text('id').notNull(),
    narrator: text('narrator').notNull(),
    value: real('value').notNull(),
    outOf: smallint('out_of').notNull(),
    ratings: integer('ratings').notNull(),
    minutes: integer('minutes'),
    shop: text('shop'),
  },
  (t) => [primaryKey({ columns: [t.workId, t.source, t.country, t.id] })],
);

/** Bestseller lists, as last read. */
export const lists = bookduet.table(
  'lists',
  {
    source: text('source').notNull(),
    country: text('country').notNull(),
    id: text('id').notNull(),
    name: text('name').notNull(),
    place: integer('place').notNull(),
    works: integer('works').array().notNull(),
    audio: boolean('audio').notNull().default(false),
    at: at('at').notNull(),
  },
  (t) => [primaryKey({ columns: [t.source, t.country, t.id] })],
);

/** When a site was last asked something that isn't about one book, or its file was last read. */
export const asked = bookduet.table(
  'asked',
  {
    source: text('source').notNull(),
    question: text('question').notNull(),
    at: at('at').notNull(),
  },
  (t) => [primaryKey({ columns: [t.source, t.question] })],
);

/** Where a reader of the server is. No reference to BookOrbit's users: its tables aren't ours to migrate. */
export const readers = bookduet.table('readers', {
  userId: integer('user_id').primaryKey(),
  country: text('country').notNull(),
});

/** What a reader changed about a source. */
export const choices = bookduet.table(
  'choices',
  {
    userId: integer('user_id').notNull(),
    source: text('source').notNull(),
    on: boolean('on'),
    /** Whether a site that needs consent may be asked about books in lists too, not only opened ones. */
    lists: boolean('lists'),
    country: text('country'),
    /** Encrypted with the server's key. */
    token: text('token'),
  },
  (t) => [primaryKey({ columns: [t.userId, t.source] })],
);

/** Where a reader is in a book on each device: one place in the text and one in the recording. */
export const places = bookduet.table(
  'places',
  {
    userId: integer('user_id').notNull(),
    /** Stays as it was when the work turns out to be another. */
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    device: text('device').notNull(),
    /** Whether the book is finished is kept as if it were a place: the same is asked of both. */
    kind: text('kind').$type<'text' | 'audio' | 'finished'>().notNull(),
    name: text('name').notNull(),
    fraction: doublePrecision('fraction').notNull(),
    /** In the app's own words: a place in the file, or milliseconds. */
    at: text('at'),
    page: integer('page'),
    chapter: text('chapter'),
    /** By the server's clock. */
    seenAt: at('seen_at').notNull(),
  },
  (t) => [primaryKey({ columns: [t.userId, t.workId, t.device, t.kind] }), index('places_work_idx').on(t.workId)],
);

/** What a reader's app gave to keep: the last copy, and an older one for when the last has next to nothing in it. */
export const copies = bookduet.table(
  'copies',
  {
    userId: integer('user_id').notNull(),
    older: boolean('older').notNull(),
    /** When the app made it, by its own clock, in milliseconds. */
    madeAt: bigint('made_at', { mode: 'number' }).notNull(),
    /** When it came, and of the older one when it was put aside. */
    keptAt: at('kept_at').notNull(),
    /** The reader said that it may take the place of a fuller one. */
    agreed: boolean('agreed').notNull().default(false),
    /** How many bytes are in it, once unpacked. */
    holds: bigint('holds', { mode: 'number' }).notNull(),
    body: bytea('body').notNull(),
  },
  (t) => [primaryKey({ columns: [t.userId, t.older] })],
);

/** Open Library's monthly files, counted. */
export const openLibraryCounts = bookduet.table('open_library_counts', {
  id: integer('id').primaryKey(),
  average: real('average').notNull(),
  ratings: integer('ratings').notNull(),
  readers: integer('readers').notNull(),
});

/** LiveLib's own list of its pages: which one has which title and author. */
export const liveLibPages = bookduet.table('live_lib_pages', {
  key: bigint('key', { mode: 'bigint' }).primaryKey(),
  id: bigint('id', { mode: 'number' }).notNull(),
});

/** The books of BookOrbit's libraries that were looked up before anyone asked. No reference: its tables aren't ours to migrate. */
export const libraryBooks = bookduet.table('library_books', {
  bookId: integer('book_id').primaryKey(),
  at: at('at').notNull().defaultNow(),
});

/** Which work each of those books is. */
export const libraryWorks = bookduet.table(
  'library_works',
  {
    bookId: integer('book_id').primaryKey(),
    /** Stays as it was when the work turns out to be another. None for a book whose title says nothing. */
    workId: integer('work_id').references(() => works.id, { onDelete: 'cascade' }),
    /** What it was found by, to see that it is called something else now. */
    called: text('called').notNull(),
    /** When its name was read. It is looked at anew when somebody changes it after that. */
    at: at('at').notNull(),
  },
  (t) => [index('library_works_work_idx').on(t.workId)],
);

/** The scores of the books of the libraries, by the sites that count for each reader: to sort a library by them. */
export const libraryScores = bookduet.table(
  'library_scores',
  {
    userId: integer('user_id').notNull(),
    bookId: integer('book_id').notNull(),
    score: real('score').notNull(),
    ratings: integer('ratings').notNull(),
    /** As `worthOf` in `score.ts`. */
    worth: real('worth').notNull(),
  },
  (t) => [primaryKey({ columns: [t.userId, t.bookId] })],
);

/** Whose scores those are, and how old. */
export const scoredLibraries = bookduet.table('scored_libraries', {
  userId: integer('user_id').primaryKey(),
  at: at('at').notNull(),
  /** The sites that counted. With others the scores have to be made anew. */
  counted: text('counted').notNull(),
});

/** What a reader said of a book, in the library or not. */
export const marks = bookduet.table(
  'marks',
  {
    userId: integer('user_id').notNull(),
    /** Stays as it was when the work turns out to be another. */
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    mark: text('mark').$type<BookMark>().notNull(),
    at: at('at').notNull().defaultNow(),
  },
  (t) => [primaryKey({ columns: [t.userId, t.workId] }), index('marks_work_idx').on(t.workId)],
);

/**
 * What a reader gave a book that isn't in the libraries, wherever they said so. It counts more than what a history says,
 * and stays when that is taken out. Null: they took back what one says.
 */
export const stars = bookduet.table(
  'stars',
  {
    userId: integer('user_id').notNull(),
    /** As in {@link marks}. */
    workId: integer('work_id')
      .notNull()
      .references(() => works.id, { onDelete: 'cascade' }),
    stars: doublePrecision('stars'),
    at: at('at').notNull().defaultNow(),
  },
  (t) => [primaryKey({ columns: [t.userId, t.workId] }), index('stars_work_idx').on(t.workId)],
);

/** How a reader wants our pages of the website. Without a row they are as they come. */
export const websites = bookduet.table('websites', {
  userId: integer('user_id').primaryKey(),
  showsRatings: boolean('shows_ratings').notNull().default(true),
  /** How they arranged Home. None for as it comes. */
  home: jsonb('home').$type<HomeArrangement>(),
});

/** What the owner of the server turned on or off for all. Without a row it is as it comes. */
export const switches = bookduet.table('switches', {
  name: text('name').primaryKey(),
  on: boolean('on').notNull(),
});

/** What became of each book put into the drop folder. No reference to BookOrbit's books: its tables aren't ours to migrate. */
export const drops = bookduet.table(
  'drops',
  {
    id: serial('id').primaryKey(),
    at: at('at').notNull().defaultNow(),
    /** Its first file, as `marks.ts` in `drop` writes it, so that nothing is told twice. */
    mark: text('mark').notNull().unique(),
    title: text('title').notNull(),
    author: text('author').notNull(),
    how: text('how').$type<DropHow>().notNull(),
    /** Where it is now. */
    bookId: integer('book_id'),
    /** The book it may be the same as. */
    otherId: integer('other_id'),
    /** Why it couldn't be filed. */
    why: text('why').$type<DropReason>(),
  },
  (t) => [index('drops_how_idx').on(t.how, t.id)],
);

/** The one library that dropped books go to. */
export const dropLibrary = bookduet.table('drop_library', {
  id: integer('id').primaryKey(),
  libraryId: integer('library_id').notNull(),
});

/** Where the files of a book go while they are moved. Whatever is here when a book is looked at anew was interrupted or failed. */
export const dropMoves = bookduet.table('drop_moves', {
  dockFileId: integer('dock_file_id').primaryKey(),
  files: jsonb('files').$type<{ from: string; to: string; size: number | null }[]>().notNull(),
  /** What is told of it in the end. */
  drop: jsonb('drop').$type<typeof drops.$inferInsert>().notNull(),
  /** Its files went back to where they came from, or are on their way. The library may know some of them by now. */
  isBack: boolean('is_back').notNull(),
});

/** The books that readers want read aloud ahead. The sound itself is kept by `voices`. */
export const madeBooks = bookduet.table(
  'made_books',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id').notNull(),
    /** The app's own name for this text read by this voice. */
    key: text('key').notNull(),
    title: text('title').notNull(),
    author: text('author').notNull(),
    voice: text('voice').notNull(),
    atNight: boolean('at_night').notNull(),
    state: text('state').$type<'Waiting' | 'Stopped' | 'Ready'>().notNull(),
    askedAt: at('asked_at').notNull().defaultNow(),
    /** How many sentences each has, and how many of them are made. */
    chapters: jsonb('chapters')
      .$type<{ title: string | null; sentences: number; made: number; /** The numbers of those that nobody can say. */ mute?: number[] }[]>()
      .notNull(),
    /** The sentences themselves, chapter by chapter. Apart, as they are long and seldom read. */
    texts: jsonb('texts').$type<string[][]>().notNull(),
    /** How many sentences each paragraph has, chapter by chapter. None from an app that doesn't say. */
    paragraphs: jsonb('paragraphs').$type<(number[] | null)[]>(),
    /** The app's own name for this text, whoever reads it. None from an app that knows of no corrections. */
    book: text('book'),
    /** Whether somebody was asked about all its words with two readings. */
    looked: boolean('looked').notNull().default(false),
  },
  (t) => [uniqueIndex('made_books_key').on(t.userId, t.key)],
);

/** How the words with two readings are said in a sentence. Only of sentences that have any. */
export const stresses = bookduet.table('stresses', {
  /** A digest of the sentence. */
  sentence: text('sentence').primaryKey(),
  /** Each word by where it begins. Null: nobody is sure. */
  told: jsonb('told').$type<{ at: number; said: string | null; byReader?: true }[]>().notNull(),
});

/** Words that a reader wants to hear said otherwise. */
export const corrections = bookduet.table(
  'corrections',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id').notNull(),
    /** Empty for all books of the reader. */
    book: text('book').notNull(),
    title: text('title'),
    word: text('word').notNull(),
    said: text('said').notNull(),
  },
  (t) => [uniqueIndex('corrections_word').on(t.userId, t.book, t.word)],
);

/** The reading histories that were brought here. Books said by hand are one too, of the format "said". */
export const histories = bookduet.table(
  'histories',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id').notNull(),
    format: text('format').notNull(),
    name: text('name').notNull(),
    buys: boolean('buys').notNull().default(false),
    at: at('at').notNull(),
    /** Whether the reader has said what counts. Nothing of it counts before. */
    done: boolean('done').notNull().default(false),
    /** Whether the app brought it. */
    fromPhone: boolean('from_phone').notNull().default(false),
  },
  (t) => [index('histories_user_idx').on(t.userId)],
);

/** A book of a history. What `history/past.ts` says of its fields goes for these too. */
export const pastBooks = bookduet.table(
  'past_books',
  {
    id: serial('id').primaryKey(),
    historyId: integer('history_id')
      .notNull()
      .references(() => histories.id, { onDelete: 'cascade' }),
    same: text('same').notNull(),
    title: text('title').notNull(),
    author: text('author').notNull(),
    isbn: text('isbn'),
    series: text('series'),
    genres: words('genres'),
    startedOn: date('started_on', { mode: 'string' }),
    finishedOn: date('finished_on', { mode: 'string' }),
    finished: boolean('finished').notNull(),
    opened: boolean('opened').notNull(),
    stars: real('stars'),
    minutes: integer('minutes'),
    forChildren: boolean('for_children').notNull(),
    /** Whether it shapes suggestions and is in the statistics. */
    counts: boolean('counts').notNull(),
    /** Stays as it was when the work turns out to be another. None for a book whose title says nothing. */
    workId: integer('work_id').references(() => works.id, { onDelete: 'set null' }),
    /** The work it may be, until the reader has said so. */
    maybeId: integer('maybe_id').references(() => works.id, { onDelete: 'set null' }),
    /** The reader said which it is, or that they don't care. */
    settled: boolean('settled').notNull().default(false),
  },
  (t) => [uniqueIndex('past_books_same').on(t.historyId, t.same), index('past_books_work_idx').on(t.workId)],
);

/** When those were read and heard. Moments are in milliseconds since 1970, and `millis` is without the pauses. */
export const pastSittings = bookduet.table(
  'past_sittings',
  {
    pastId: integer('past_id')
      .notNull()
      .references(() => pastBooks.id, { onDelete: 'cascade' }),
    heard: boolean('heard').notNull(),
    startedAt: bigint('started_at', { mode: 'number' }).notNull(),
    endedAt: bigint('ended_at', { mode: 'number' }).notNull(),
    millis: integer('millis').notNull(),
  },
  (t) => [primaryKey({ columns: [t.pastId, t.heard, t.startedAt] })],
);

/** What a reader said they like. Without a row they said nothing. */
export const tastes = bookduet.table('tastes', {
  userId: integer('user_id').primaryKey(),
  /** In their own words, in any language. */
  words: text('words').notNull().default(''),
  likes: jsonb('likes').$type<Liking[]>().notNull().default([]),
  never: jsonb('never').$type<Liking[]>().notNull().default([]),
  /** From 0, not at all, to 3, above all. */
  popular: smallint('popular').notNull().default(2),
});

/** What a reader's app and the website agree on besides the rest. */
export const shares = bookduet.table('shares', {
  userId: integer('user_id').primaryKey(),
  /** The app remembers under it what was shared. A server set up anew has another. */
  id: text('id').notNull(),
  /** The histories that the reader took out, so that the app does too. */
  removed: integer('removed')
    .array()
    .notNull()
    .default(sql`'{}'::int[]`),
  /** What Home on the phone is made of, by the app's own names. */
  home: jsonb('home').$type<string[]>(),
});
