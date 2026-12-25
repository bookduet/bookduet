import { priceIn } from '../../countries';
import { theBook } from '../../../works/names';
import type { Ask, FoundOffer, InfoSource, Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

interface Volume {
  volumeInfo?: { title?: string; authors?: string[]; industryIdentifiers?: { identifier?: string }[] };
  saleInfo?: { saleability?: string; buyLink?: string; retailPrice?: { amount?: number; currencyCode?: string } };
}

/** Where Google sells the book, and for how much when the reader has a key for Google Books. */
export class GooglePlay implements InfoSource {
  readonly id = 'googleplay';
  readonly name = 'Google Play Books';
  readonly kind = 'Shop';
  // https://developers.google.com/books/docs/v1/using, /books/terms and https://developers.google.com/terms (5e), read in December 2026.
  readonly about =
    'An official API with a free key. Its answers may not be kept in a database, so a price is asked each time and there are no ratings from it.';
  readonly pace = { everyMs: 300, perDay: 1000 };
  readonly keepsDays = 0;

  async offers(book: Wanted, ask: Ask): Promise<FoundOffer[]> {
    const offer = { shop: this.id, name: this.name, rights: 'KeptIfUnprotected' as const };
    const search = link('https://play.google.com/store/search', { q: shopWords(book), c: 'books', gl: ask.country });
    // Without a price it is still the way there.
    const found = ask.token ? await this.forSale(book, ask.token, ask).catch(() => null) : null;
    return [{ ...offer, address: search, ...found }];
  }

  private async forSale(book: Wanted, key: string, ask: Ask): Promise<Pick<FoundOffer, 'address' | 'price'> | null> {
    const question = { q: shopWords(book), country: ask.country, filter: 'paid-ebooks', maxResults: '10' };
    // In a header, as an address may end up in a log on the way.
    const answer = await ask.json<{ items?: Volume[] }>(link('https://www.googleapis.com/books/v1/volumes', question), {
      headers: { 'x-goog-api-key': key },
    });
    const volumes = (answer?.items ?? []).flatMap(({ volumeInfo, saleInfo }) => {
      if (!volumeInfo?.title || saleInfo?.saleability !== 'FOR_SALE' || !saleInfo.buyLink) return [];
      const { amount, currencyCode } = saleInfo.retailPrice ?? {};
      return [
        {
          names: [{ title: volumeInfo.title, author: volumeInfo.authors?.join('; ') ?? '' }],
          isbns: volumeInfo.industryIdentifiers?.flatMap((each) => each.identifier ?? []),
          address: saleInfo.buyLink,
          price: amount && currencyCode ? priceIn(ask.country, amount, currencyCode) : undefined,
        },
      ];
    });
    const found = theBook(book, volumes);
    return found ? { address: found.address, price: found.price } : null;
  }
}
