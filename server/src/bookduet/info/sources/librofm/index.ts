import type { FoundOffer, InfoSource, Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

/** A way into its search. Its audiobooks have no protection. */
export class LibroFm implements InfoSource {
  readonly id = 'librofm';
  readonly name = 'Libro.fm';
  readonly kind = 'Shop';
  // https://libro.fm/robots.txt, read in December 2026. Its terms page refuses programs.
  readonly about = 'No open API was found. A link, and nothing is read.';
  readonly countries = ['GB', 'US', 'CA'];
  readonly pace = { everyMs: 0 };
  readonly keepsDays = 0;

  offers(book: Wanted): FoundOffer[] {
    return [{ shop: this.id, name: this.name, address: link('https://libro.fm/search', { q: shopWords(book) }), rights: 'Kept', audio: true }];
  }
}
