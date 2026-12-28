import { audibleSite } from '../../countries';
import { languageOf, sameBook, searchedBy } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Wanted } from '../../info-source';
import { link } from '../../links';

const PARTS = 'product_desc,product_extended_attrs,media,product_attrs,series,contributors,rating';

interface Distribution {
  average_rating?: number;
  num_ratings?: number;
}

interface Product {
  asin: string;
  title?: string;
  language?: string;
  runtime_length_min?: number;
  authors?: { name: string }[];
  narrators?: { name: string }[];
  rating?: { performance_distribution?: Distribution; story_distribution?: Distribution };
}

/** Listeners rate the story and the narration apart, as no other site does. */
export class Audible implements InfoSource {
  readonly id = 'audible';
  readonly name = 'Audible';
  readonly kind = 'Ratings';
  // https://www.audible.co.uk/legal/conditions-of-use, read in December 2026.
  readonly about =
    'The catalogue its own app asks, without an account. It is not offered to others, and the conditions forbid data mining. One request a book, at most 300 a day.';
  readonly askFirst =
    "Audible's conditions don't allow automated reading. Your server would ask its catalogue about the books you open, one request each, without your account. Audible may block your server's address.";
  readonly narration = true;
  readonly perCountry = true;
  readonly pace = { everyMs: 5000, perDay: 300 };
  readonly keepsDays = 60;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const site = audibleSite(ask.country);
    const [{ title, author }] = searchedBy(book.names);
    const question = { keywords: `${title} ${author}`, num_results: '10', response_groups: PARTS };
    const answer = await ask.json<{ products?: Product[] }>(link(`https://api.${site}/1.0/catalog/products`, question));
    if (!Array.isArray(answer?.products)) throw new SiteProblem('broken', 'an answer without books');
    const recordings = answer.products.filter((product) => product.title && sameBook(book, namesOf(product)) === 'sure');
    const [best] = [...recordings].sort((a, b) => storyOf(b).ratings - storyOf(a).ratings);
    if (!best) return null;
    const ratings = recordings.reduce((sum, each) => sum + storyOf(each).ratings, 0);
    return {
      id: best.asin,
      ...namesOf(best),
      audio: true,
      minutes: best.runtime_length_min,
      // Each recording has its own ratings of the same story.
      value: ratings > 0 ? recordings.reduce((sum, each) => sum + storyOf(each).value * storyOf(each).ratings, 0) / ratings : null,
      outOf: 5,
      ratings,
      address: `https://www.${site}/pd/${best.asin}`,
      narrations: recordings.flatMap((each) => {
        const { average_rating: value, num_ratings: heard } = each.rating?.performance_distribution ?? {};
        const narrator = each.narrators?.map((person) => person.name).join(', ');
        if (!narrator || !value || !heard) return [];
        return [{ id: each.asin, narrator, value, outOf: 5, ratings: heard, minutes: each.runtime_length_min, shop: this.name }];
      }),
    };
  }
}

function namesOf(product: Product) {
  const authors = product.authors?.map((person) => person.name) ?? [];
  return { names: [{ title: product.title!, author: authors[0] ?? '', language: languageOf(product.language) }], authors };
}

function storyOf(product: Product) {
  const { average_rating: value, num_ratings: ratings } = product.rating?.story_distribution ?? {};
  return { value: value ?? 0, ratings: value ? (ratings ?? 0) : 0 };
}
