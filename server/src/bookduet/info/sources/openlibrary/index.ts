import { Inject, Injectable } from '@nestjs/common';
import { sql } from 'drizzle-orm';

import { DB } from '../../../../db/db.module';
import type { Db } from '../../../db/db';
import { openLibraryCounts } from '../../../db/schema';
import { byNumber, searchedBy, titleKey, theBook } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Search, type Wanted } from '../../info-source';
import { link } from '../../links';
import { countDumps, type Counts } from './dumps';

const SITE = 'https://openlibrary.org';
const FIELDS =
  'key,title,subtitle,author_name,author_alternative_name,first_publish_year,language,subject,cover_i,number_of_pages_median,' +
  'editions,editions.title,editions.subtitle,editions.language,editions.isbn';
/** Rated often enough to be known before anyone has the book: some 74,000 books, in half an hour. Asked for one by one they would take days. */
const WORTH_KNOWING = 2;
const PER_REQUEST = 50;
/** One bad answer in between leaves out its 50 books, and so many in a row mean that the site is down. */
const MOST_BROKEN = 5;

export interface Doc {
  key: string;
  title: string;
  subtitle?: string;
  author_name?: string[];
  author_alternative_name?: string[];
  first_publish_year?: number;
  language?: string[];
  subject?: string[];
  cover_i?: number;
  number_of_pages_median?: number;
  editions?: { docs?: { title?: string; subtitle?: string; language?: string[]; isbn?: string[] }[] };
}

/** The largest open catalogue of books, with a monthly file of all its ratings. */
@Injectable()
export class OpenLibrary implements InfoSource {
  readonly id = 'openlibrary';
  readonly name = 'Open Library';
  readonly kind = 'Ratings';
  // https://openlibrary.org/developers/api and /developers/dumps, read in December 2026.
  readonly about =
    'Free for all. One request a second, answers for many books at once where possible, and the monthly files instead of the API for ratings and readers.';
  readonly pace = { everyMs: 1100 };
  readonly keepsDays = 30;
  readonly saysMoreOpened = true;
  readonly file = { everyDays: 30, read: (ask: Ask) => this.readFiles(ask) };

  constructor(@Inject(DB) private readonly db: Db) {}

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    // Its API still counts the ratings that `dumps.ts` leaves out, so there is no rating until the file is read.
    if (!(await this.fileIsRead())) throw new SiteProblem('later', 'its file is not read yet');
    const found = book.id && !ask.opened ? { id: book.id, names: book.names } : await this.lookUp(book, ask);
    if (!found) return null;
    const text = ask.opened ? await this.textOf(found.id, ask) : null;
    return { ...found, text, ...(await this.numbersOf([found.id])).get(found.id) };
  }

  async search(search: Search, ask: Ask): Promise<Found[]> {
    const question: Record<string, string> = 'author' in search ? { author: search.author, sort: 'readinglog' } : { q: search.text };
    return this.withNumbers(await this.docs({ ...question, limit: '40' }, ask));
  }

  private async lookUp(book: Wanted, ask: Ask): Promise<Found | null> {
    if (book.id) return (await this.docs({ q: `key:"/works/${book.id}"`, limit: '1' }, ask)).at(0) ?? null;
    for (const isbn of book.isbns.slice(0, 1)) {
      const [found] = await this.docs({ q: `isbn:${isbn}`, limit: '1' }, ask);
      // The number says it is the same, but its answer doesn't always repeat the number.
      if (found && byNumber(book, found)) return found;
    }
    const short = searchedBy(book.names);
    // Of several books with that name, the whole title brings up the one with this subtitle.
    const whole = { title: book.names[0].title.replace(/\s*[([][^)\]]*[)\]]/g, ''), author: short[0].author };
    for (const { title, author } of titleKey(whole.title) === titleKey(short[0].title) ? short : [...short, whole]) {
      // Any words, as its search by title and author misses titles that begin with an article. Its signs, such as a colon, mean something.
      const found = theBook(book, await this.docs({ q: wordsOf(`${title} ${author}`), limit: '10' }, ask));
      if (found) return found;
    }
    return null;
  }

  private async docs(question: Record<string, string>, ask: Ask): Promise<Found[]> {
    const answer = await ask.json<{ docs?: Doc[] }>(link(`${SITE}/search.json`, { ...question, fields: FIELDS }));
    if (!Array.isArray(answer?.docs)) throw new SiteProblem('broken', 'an answer without books');
    return answer.docs.flatMap(foundOf);
  }

  private async textOf(id: string, ask: Ask): Promise<Found['text']> {
    const work = await ask.json<{ description?: string | { value?: string } }>(`${SITE}/works/${id}.json`);
    const text = typeof work?.description === 'string' ? work.description : work?.description?.value;
    // Below a line are the site's own notes.
    return text ? { language: 'en', text: text.split(/\r?\n-{4,}/)[0] } : null;
  }

  private async fileIsRead(): Promise<boolean> {
    return (await this.db.select({ id: openLibraryCounts.id }).from(openLibraryCounts).limit(1)).length > 0;
  }

  private async withNumbers(found: Found[]): Promise<Found[]> {
    const numbers = await this.numbersOf(found.map((each) => each.id));
    return found.map((each) => ({ ...each, ...numbers.get(each.id) }));
  }

  private async numbersOf(ids: string[]): Promise<Map<string, Partial<Found>>> {
    if (ids.length === 0) return new Map();
    const rows = await this.db
      .select()
      .from(openLibraryCounts)
      .where(sql`${openLibraryCounts.id} in (${sql.join(ids.map(numberOf), sql`, `)})`);
    return new Map(
      rows.map((row) => [
        `OL${row.id}W`,
        { value: row.average, outOf: 5, ratings: row.ratings, readers: Math.max(row.readers, row.ratings), address: `${SITE}/works/OL${row.id}W` },
      ]),
    );
  }

  private async *readFiles(ask: Ask): AsyncIterable<Found[]> {
    const counts = await countDumps(ask);
    // Half a file would take the ratings of the other half away.
    if (counts.size < (await this.db.$count(openLibraryCounts)) / 2) throw new SiteProblem('broken', 'its file is too short');
    await this.store(counts);
    const best = await this.db
      .select({ id: openLibraryCounts.id })
      .from(openLibraryCounts)
      .where(sql`${openLibraryCounts.ratings} >= ${WORTH_KNOWING}`)
      .orderBy(sql`${openLibraryCounts.ratings} desc`);
    let broken = 0;
    for (let at = 0; at < best.length; at += PER_REQUEST) {
      const keys = best.slice(at, at + PER_REQUEST).map((row) => `"/works/OL${row.id}W"`);
      let docs: Found[];
      try {
        docs = await this.docs({ q: `key:(${keys.join(' OR ')})`, limit: String(PER_REQUEST) }, ask);
        broken = 0;
      } catch (error) {
        const goesOn = !(error instanceof SiteProblem) || error.kind === 'broken';
        if (!goesOn || ++broken === MOST_BROKEN) throw error;
        continue;
      }
      yield await this.withNumbers(docs);
    }
  }

  private async store(counts: Counts): Promise<void> {
    await this.db.transaction(async (tx) => {
      await tx.delete(openLibraryCounts);
      let rows: (typeof openLibraryCounts.$inferInsert)[] = [];
      for (const [id, { sum, ratings, readers }] of counts) {
        rows.push({ id, average: sum / ratings, ratings, readers });
        if (rows.length === 5000) {
          await tx.insert(openLibraryCounts).values(rows);
          rows = [];
        }
      }
      if (rows.length > 0) await tx.insert(openLibraryCounts).values(rows);
    });
  }
}

const wordsOf = (text: string) => text.replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ').trim();
const numberOf = (id: string) => sql`${Number(/^OL(\d+)W$/.exec(id)?.[1] ?? 0)}::int`;

const titlesOf = ({ title, subtitle }: { title?: string; subtitle?: string }) =>
  title ? [title, ...(subtitle ? [`${title}: ${subtitle}`] : [])] : [];

function foundOf(doc: Doc): Found[] {
  const id = /^\/works\/(OL\d+W)$/.exec(doc.key ?? '')?.[1];
  if (!id || !doc.title) return [];
  const author = doc.author_name?.join('; ') ?? '';
  const editions = doc.editions?.docs ?? [];
  return [
    {
      id,
      names: [
        ...titlesOf(doc).map((title) => ({ title, author })),
        ...editions.flatMap((edition) => titlesOf(edition).map((title) => ({ title, author, language: edition.language?.[0] }))),
      ],
      authors: doc.author_alternative_name?.slice(0, 40),
      isbns: editions.flatMap((edition) => edition.isbn ?? []),
      languages: doc.language,
      year: doc.first_publish_year,
      // Of a novel it means that it plays in the past, or that someone studies it.
      genres: doc.subject?.some((subject) => /\bfiction\b/i.test(subject)) ? doc.subject.filter((subject) => subject !== 'History') : doc.subject,
      pages: doc.number_of_pages_median,
      cover: doc.cover_i ? `https://covers.openlibrary.org/b/id/${doc.cover_i}-L.jpg` : null,
      address: `${SITE}/works/${id}`,
    },
  ];
}
