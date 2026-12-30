import { priceIn } from '../../countries';
import { theBook } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type FoundList, type FoundOffer, type InfoSource, type Wanted } from '../../info-source';
import { link, shopWords } from '../../links';

const CHARTS = 'https://rss.marketingtools.apple.com/api/v2';
const MOST = 50;
/** Its charts are always there. */
const HOME = 'US';

interface Item {
  trackId?: number;
  trackName?: string;
  trackViewUrl?: string;
  formattedPrice?: string;
  collectionId?: number;
  collectionName?: string;
  collectionViewUrl?: string;
  collectionPrice?: number;
  currency?: string;
  artistName?: string;
}

interface Chart {
  feed?: { results?: { id: string; name?: string; artistName?: string; artworkUrl100?: string; genres?: { name?: string }[] }[] };
}

/** Prices and bestsellers of nearly every country, offered for others to show. */
export class AppleBooks implements InfoSource {
  readonly id = 'apple';
  readonly name = 'Apple Books';
  readonly kind = 'Shop';
  // https://performance-partners.apple.com/search-api and https://rss.marketingtools.apple.com, read in December 2026.
  readonly about =
    'Official and without a key: a search with prices, about 20 requests a minute, to lead people to its shop, and the charts of each country.';
  readonly pace = { everyMs: 3000 };
  readonly keepsDays = 1;

  async lists(ask: Ask): Promise<FoundList[]> {
    const charts = [
      { id: 'books', name: 'Apple Books', path: `books/top-paid/${MOST}/books.json`, audio: false },
      { id: 'audiobooks', name: 'Apple Audiobooks', path: `audio-books/top/${MOST}/audio-books.json`, audio: true },
    ];
    const chartOf = (country: string, path: string) => ask.json<Chart>(`${CHARTS}/${country.toLowerCase()}/${path}`);
    const lists: FoundList[] = [];
    for (const { id, name, path, audio } of charts) {
      let chart: Chart | null;
      try {
        chart = await chartOf(ask.country, path);
      } catch (error) {
        // This is its answer for a country without charts, such as Serbia. Then those of another country are there.
        const hasNone = error instanceof SiteProblem && error.message === 'status 500' && !audio && ask.country !== HOME;
        if (!hasNone) throw error;
        await chartOf(HOME, path);
        break;
      }
      const books = (chart?.feed?.results ?? []).flatMap((book): Found[] => {
        if (!book.name) return [];
        const cover = book.artworkUrl100?.replace(/\/\d+x\d+bb\.\w+$/, '/600x600bb.jpg');
        const genres = book.genres?.flatMap((genre) => genre.name ?? []);
        return [{ id: book.id, ...calledOf(book.name, book.artistName ?? ''), cover, genres, ...(audio ? { audio } : {}) }];
      });
      // Some countries, such as Russia, have a shop without a chart.
      if (books.length > 0) lists.push({ id, name, audio, books });
    }
    return lists;
  }

  async offers(book: Wanted, ask: Ask): Promise<FoundOffer[]> {
    const asked = await Promise.allSettled([this.offer(book, 'ebook', ask), this.offer(book, 'audiobook', ask)]);
    const [failed, ...more] = asked.flatMap((each) => (each.status === 'rejected' ? [each.reason as Error] : []));
    if (failed && more.length > 0) throw failed;
    return asked.flatMap((each) => (each.status === 'fulfilled' && each.value) || []);
  }

  private async offer(book: Wanted, entity: 'ebook' | 'audiobook', ask: Ask): Promise<FoundOffer | null> {
    const question = { term: shopWords(book), entity, limit: '10', country: ask.country };
    const answer = await ask.json<{ results?: Item[] }>(link('https://itunes.apple.com/search', question));
    const items = (answer?.results ?? []).flatMap((item) => {
      const [id, title, address] = [
        item.trackId ?? item.collectionId,
        item.trackName ?? item.collectionName,
        item.trackViewUrl ?? item.collectionViewUrl,
      ];
      return id && title && address ? [{ item, address, names: [{ title, author: item.artistName ?? '' }] }] : [];
    });
    const found = theBook(book, items);
    if (!found) return null;
    const { formattedPrice, collectionPrice, currency } = found.item;
    return {
      shop: this.id,
      name: this.name,
      address: found.address,
      price: formattedPrice ?? (collectionPrice && currency ? priceIn(ask.country, collectionPrice, currency) : undefined),
      rights: 'TheirAppOnly',
      title: found.names[0].title,
      audio: entity === 'audiobook',
    };
  }
}

/** Its audiobooks are called "The Fifth Kingdom: Kingdoms, Book 5 (Unabridged)". */
function calledOf(name: string, author: string): Pick<Found, 'names' | 'series'> {
  const whole = name.replace(/\s*\((?:un)?abridged\)$/i, '');
  const [, title, series, number] = /^(.+): (.+), Book ([\d.]+)$/.exec(whole) ?? [];
  return title ? { names: [{ title, author }], series: { name: series, number: Number(number) } } : { names: [{ title: whole, author }] };
}
