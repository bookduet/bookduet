import { sameBook, searchedBy } from '../../../works/names';
import { SiteProblem, type Ask, type Found, type InfoSource, type Wanted } from '../../info-source';
import { searchOn } from './page';

const SITE = 'https://books.yandex.ru';

/** How many read a book in Russian. It asks its readers for feelings and not for stars, so there is no score. */
export class YandexBooks implements InfoSource {
  readonly id = 'yandexbooks';
  readonly name = 'Yandex Books';
  readonly kind = 'Ratings';
  // https://yandex.ru/legal/yandex_books_termsofuse/ru/ and https://books.yandex.ru/robots.txt, read in December 2026.
  readonly about =
    'No API for others. Its terms are for personal use and forbid copying its content; its robots.txt closes /api/ and leaves the search open. One search page a book, only the number of readers is kept, at most 300 a day.';
  readonly askFirst =
    "Yandex Books has no way in for other apps, and its terms allow personal use only. Your server would open its search for a book you open and keep the number of readers. Yandex may ask your server's address to prove it is human.";
  readonly reactionsOnly = true;
  readonly pace = { everyMs: 6000, perDay: 300 };
  readonly keepsDays = 60;

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const [{ title, author }] = searchedBy([book.names.find((name) => /\p{Script=Cyrillic}/u.test(name.title)) ?? book.names[0]]);
    const html = await ask.text(`${SITE}/search/all/${encodeURIComponent(`${title} ${author}`)}`);
    if (html === null) return null;
    const page = searchOn(html);
    if (!page) throw new SiteProblem('refused', 'a puzzle instead of the page');
    const editions = page.flatMap(({ book: found, __typename }) => {
      if (!found?.initUuid || !found.name) return [];
      const authors = found.authors?.flatMap((person) => person.name ?? []) ?? [];
      const names = [{ title: found.name, author: authors[0] ?? '', language: 'ru' }];
      return [{ id: found.initUuid, names, authors, audio: __typename === 'AudioBook', readers: found.auditory?.total ?? 0 }];
    });
    const same = editions.filter((each) => sameBook(book, each) === 'sure');
    // Many have an edition of their own with a few readers. Adding them up would count some twice.
    const [most] = same.sort((a, b) => b.readers - a.readers);
    return most ? { ...most, audio: same.some((each) => each.audio), address: `${SITE}/${most.audio ? 'audiobooks' : 'books'}/${most.id}` } : null;
  }
}
