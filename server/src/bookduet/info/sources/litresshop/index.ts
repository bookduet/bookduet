import type { FoundOffer, InfoSource, Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

/** A way into its search. */
export class LitresShop implements InfoSource {
  readonly id = 'litres-shop';
  readonly name = 'Litres';
  readonly kind = 'Shop';
  // https://www.litres.ru/pages/litres_oferta/, read in December 2026: 3.3.2 forbids bots, parsers and scripts.
  readonly about = 'Its offer forbids reading it with programs, and its API is for sales partners. A link, and nothing is read.';
  readonly countries = ['RU'];
  readonly pace = { everyMs: 0 };
  readonly keepsDays = 0;

  offers(book: Wanted): FoundOffer[] {
    const address = link('https://www.litres.ru/search/', { q: shopWords(book) });
    const offer = { shop: 'litres', name: this.name, address, rights: 'KeptIfUnprotected' as const };
    return [offer, { ...offer, audio: true }];
  }
}
