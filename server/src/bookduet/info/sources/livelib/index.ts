import { Inject, Injectable } from '@nestjs/common';
import * as cheerio from 'cheerio';
import { inArray } from 'drizzle-orm';

import { DB } from '../../../../db/db.module';
import type { Db } from '../../../db/db';
import { liveLibPages } from '../../../db/schema';
import { sameBook, searchedBy } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Wanted } from '../../info-source';
import { plainText } from '../../texts';
import { pageKey, pagesIn, partsIn } from './pages';

const SITE = 'https://www.livelib.ru';

interface PageBook {
  '@type'?: string;
  name?: string;
  author?: { name?: string } | { name?: string }[];
  description?: string;
  image?: string | { url?: string };
  aggregateRating?: { ratingValue?: number | string; bestRating?: number | string; ratingCount?: number | string };
}

/** The largest Russian site for readers. */
@Injectable()
export class LiveLib implements InfoSource {
  readonly id = 'livelib';
  readonly name = 'LiveLib';
  readonly kind = 'Ratings';
  // https://www.livelib.ru/robots.txt and /sitemap.xml, read in December 2026. Its agreement could not be opened from here.
  readonly about =
    'No API. Its robots.txt closes the search and leaves the pages of books open, and it lists them all in a sitemap. So a book is found in that list, and only its own page is opened. At most 300 a day.';
  readonly askFirst =
    "LiveLib has no way in for other apps. Your server would load its public list of pages, some 45 MB once in three months, and open the page of a book you open. LiveLib may block your server's address.";
  readonly pace = { everyMs: 6000, perDay: 300 };
  readonly keepsDays = 60;
  readonly file = { everyDays: 90, read: (ask: Ask) => this.readPages(ask) };

  constructor(@Inject(DB) private readonly db: Db) {}

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const id = book.id ?? (await this.lookUp(book));
    const html = id && (await ask.text(`${SITE}/book/${id}`));
    if (!html) return null;
    const found = readPage(id, html);
    // The list says only what the address is called, so the page has the last word.
    return book.id || sameBook(book, found) !== 'no' ? found : null;
  }

  private async lookUp(book: Wanted): Promise<string | null> {
    if ((await this.db.$count(liveLibPages)) === 0) throw new SiteProblem('later', 'its list is not read yet');
    const keys = [...book.names, ...searchedBy(book.names)].flatMap(({ title, author }) => [
      pageKey(`${title} ${author}`),
      pageKey(`${author} ${title}`),
    ]);
    if (keys.length === 0) return null;
    const pages = await this.db.select().from(liveLibPages).where(inArray(liveLibPages.key, keys)).orderBy(liveLibPages.id).limit(1);
    return pages.length > 0 ? String(pages[0].id) : null;
  }

  private async *readPages(ask: Ask): AsyncIterable<Found[]> {
    const parts: string[] = [];
    for await (const line of ask.lines(`${SITE}/sitemap.xml`)) parts.push(...partsIn(line));
    if (parts.length === 0) throw new SiteProblem('broken', 'a sitemap without books');
    for (const part of parts) {
      let pages: ReturnType<typeof pagesIn> = [];
      for await (const line of ask.lines(part)) {
        pages.push(...pagesIn(line));
        if (pages.length >= 5000) pages = await this.store(pages);
      }
      await this.store(pages);
      yield [];
    }
  }

  private async store(pages: ReturnType<typeof pagesIn>): Promise<[]> {
    // The oldest page of a book has the most ratings, and the list begins with the oldest.
    if (pages.length > 0) await this.db.insert(liveLibPages).values(pages).onConflictDoNothing();
    return [];
  }
}

export function readPage(id: string, html: string): Found {
  const $ = cheerio.load(html);
  const book = $('script[type="application/ld+json"]')
    .toArray()
    .flatMap((script) => booksIn($(script).text()))
    .at(0);
  if (!book?.name) throw new SiteProblem('refused', 'a puzzle instead of the page');
  const authors = [book.author ?? []].flat().flatMap((author) => author.name ?? []);
  const { ratingValue, bestRating, ratingCount } = book.aggregateRating ?? {};
  const outOf = Number(bestRating) || 5;
  const read = /Прочитал[аи]?\s*([\d\s]+)/.exec($('body').text())?.[1].replace(/\s/g, '');
  const isbn = $('meta[property="book:isbn"]').attr('content');
  return {
    id,
    names: [{ title: book.name, author: authors[0] ?? '', language: /\p{Script=Cyrillic}/u.test(book.name) ? 'ru' : null }],
    authors,
    isbns: isbn ? isbn.split(',') : [],
    text: book.description ? { language: 'ru', text: plainText(book.description) } : null,
    cover: typeof book.image === 'string' ? book.image : book.image?.url,
    // Its pages show five stars and carry the same number out of ten.
    value: ratingValue ? (Number(ratingValue) / outOf) * 5 : null,
    outOf: 5,
    ratings: Number(ratingCount) || 0,
    readers: read ? Number(read) : null,
    address: `${SITE}/book/${id}`,
  };
}

function booksIn(json: string): PageBook[] {
  try {
    const data = JSON.parse(json) as PageBook & { '@graph'?: PageBook[] };
    return (data['@graph'] ?? [data]).filter((each) => each['@type'] === 'Book');
  } catch {
    return [];
  }
}
