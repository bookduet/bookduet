import { amazonSite, audibleSite } from '../../countries';
import type { Ask, FoundOffer, InfoSource, Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

/** A way into the search of both, on the site of the reader's country. */
export class AmazonShop implements InfoSource {
  readonly id = 'amazon-shop';
  readonly name = 'Amazon and Audible';
  readonly kind = 'Shop';
  // https://www.amazon.co.uk/robots.txt and https://www.audible.co.uk/legal/conditions-of-use, read in December 2026.
  readonly about = 'Neither lets other programs read its prices. Links, and nothing is read.';
  readonly pace = { everyMs: 0 };
  readonly keepsDays = 0;

  offers(book: Wanted, ask: Ask): FoundOffer[] {
    const [amazon, audible] = [amazonSite(ask.country), audibleSite(ask.country)].map((site) => `https://www.${site}`);
    const words = shopWords(book);
    return [
      { shop: 'amazon', name: 'Amazon', address: link(`${amazon}/s`, { k: words, i: 'digital-text' }), rights: 'TheirAppOnly' },
      { shop: 'audible', name: 'Audible', address: link(`${audible}/search`, { keywords: words }), rights: 'TheirAppOnly', audio: true },
    ];
  }
}
