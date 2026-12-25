import { isbn10FromIsbn13 } from '../../../../common/text-match/isbn-normalize';
import { parseBookPage } from '../../../../modules/metadata-fetch/providers/amazon/amazon.scraper';
import { byNumber } from '../../../works/names';
import { amazonSite } from '../../countries';
import { SiteProblem, type Ask, type Found, type InfoSource, type Wanted } from '../../info-source';

/** The buyers' ratings on the site of the reader's country. */
export class Amazon implements InfoSource {
  readonly id = 'amazon';
  readonly name = 'Amazon';
  readonly kind = 'Ratings';
  // https://www.amazon.co.uk/robots.txt, read in December 2026; the conditions of use as quoted in the design report.
  readonly about =
    "Its conditions forbid data mining and robots, and its API is only for sites that sell for it. The book's own page, by its ISBN, and nothing else: no search and no lists. At most 200 a day.";
  readonly askFirst =
    "Amazon's conditions don't allow automated reading, and it often answers with a puzzle instead of the page. Your server would open the page of a book you open, once every two months. Amazon may block your server's address.";
  readonly perCountry = true;
  readonly pace = { everyMs: 8000, perDay: 200 };
  readonly keepsDays = 60;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const number = book.isbns.flatMap((isbn) => isbn10FromIsbn13(isbn) ?? []).at(0);
    if (!number) return null;
    const address = `https://www.${amazonSite(ask.country)}/dp/${number}`;
    const html = await ask.text(address);
    if (html === null) return null;
    const page = parseBookPage(html);
    if (!page.title) throw new SiteProblem('refused', 'a puzzle instead of the page');
    const names = [{ title: page.title, author: page.authors?.join('; ') ?? '' }];
    if (!byNumber(book, { names })) return null;
    return { id: number, names, isbns: [number], value: page.communityRating, outOf: 5, ratings: page.communityRatingCount, address };
  }
}
