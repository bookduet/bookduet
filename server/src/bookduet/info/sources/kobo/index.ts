import { languageIn } from '../../countries';
import type { Ask, FoundOffer, InfoSource, Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

const LANGUAGES = ['de', 'en', 'es', 'fr', 'it', 'ja', 'nl', 'pt', 'tr'];

/** A way into its search. */
export class Kobo implements InfoSource {
  readonly id = 'kobo';
  readonly name = 'Kobo';
  readonly kind = 'Shop';
  // https://www.kobo.com/robots.txt, read in December 2026.
  readonly about = 'No open API for prices was found. A link, and nothing is read.';
  readonly pace = { everyMs: 0 };
  readonly keepsDays = 0;

  offers(book: Wanted, ask: Ask): FoundOffer[] {
    const language = LANGUAGES.includes(languageIn(ask.country)) ? languageIn(ask.country) : 'en';
    const search = `https://www.kobo.com/${ask.country.toLowerCase()}/${language}/search`;
    // Some publishers sell without protection there, and its page says which.
    const offer = { shop: this.id, name: this.name, rights: 'KeptIfUnprotected' as const };
    return [
      { ...offer, address: link(search, { query: shopWords(book) }) },
      { ...offer, address: link(search, { query: shopWords(book), fcmedia: 'Audiobook' }), rights: 'TheirAppOnly', audio: true },
    ];
  }
}
