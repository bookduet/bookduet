import { languageOf, sameAuthor, searchedBy, theBook, type Name } from '../../../works/names';
import type { Ask, Found, InfoSource, Search, Wanted } from '../../info-source';
import { link } from '../../links';

const API = 'https://api.fantlab.ru';
/** What is a book, among reviews, excerpts, films and cycles. */
const BOOKS = new Set([
  'novel',
  'story',
  'shortstory',
  'collection',
  'piece',
  'poem',
  'graphicnovel',
  'epic',
  'documental',
  'tale',
  'omnibus',
  'anthology',
]);

const MOST_SAGAS = 200;

/** Its server is written in Perl: a number may come as text. */
type Number_ = number | string | null;

interface SearchWork {
  work_id: Number_;
  rusname?: string;
  name?: string;
  altname?: string;
  all_autor_rusname?: string;
  all_autor_name?: string;
  midmark_by_weight?: Number_[] | Number_;
  markcount?: Number_;
  name_eng?: string;
  year?: Number_;
}

interface Work {
  work_id: Number_;
  work_name?: string;
  work_name_orig?: string;
  work_name_alts?: string[];
  authors?: { type?: string; name?: string; name_orig?: string }[];
  work_year?: Number_;
  work_description?: string;
  lang_code?: string;
  image?: string;
  rating?: { rating?: Number_; voters?: Number_ };
  translations?: { lang_code?: string; translations?: { titles?: { title?: string }[] }[] }[];
  classificatory?: { genre_group?: { genre_group_id?: Number_; genre?: Genre[] }[] };
  work_root_saga?: { work_id: Number_; work_name?: string; work_type?: string }[];
  children?: Child[];
}

interface Child {
  work_id: Number_;
  deep?: Number_;
  plus?: Number_;
  work_type_name?: string | null;
  work_name?: string;
  work_name_orig?: string;
  work_year?: Number_;
}

interface Genre {
  label?: string;
  percent?: Number_;
  genre?: Genre[];
}

interface Analog {
  work_id: Number_;
  rusname?: string;
  name?: string;
  autor1_name?: string;
  autor1_rusname?: string;
  year?: Number_;
}

/** Science fiction and fantasy, and much of what its readers read besides; Russian and translated. */
export class FantLab implements InfoSource {
  readonly id = 'fantlab';
  readonly name = 'FantLab';
  readonly kind = 'Ratings';
  // https://github.com/FantLab/FantLab-API and https://fantlab.ru/about, read in December 2026.
  readonly about =
    'An open, documented API without a key. What it says may be used with a link to the page it comes from. It names no limit; one request in 700 ms.';
  readonly pace = { everyMs: 700 };
  readonly keepsDays = 45;
  private readonly sagas = new Map<string, Promise<Work | null>>();

  async find(book: Wanted, ask: Ask): Promise<Found | null> {
    const id = book.id ?? (await this.lookUp(book, ask));
    const work = id && (await ask.json<Work>(`${API}/work/${id}/extended`));
    if (!work) return null;
    const root = work.work_root_saga?.[0]?.work_id;
    const saga = root ? await this.saga(String(root), ask) : null;
    return { ...foundOf(work), series: saga && seriesIn(saga, work.work_id) };
  }

  async search(search: Search, ask: Ask): Promise<Found[]> {
    const found = await this.works('author' in search ? search.author : search.text, ask);
    return 'author' in search ? found.filter((book) => book.names.some((name) => sameAuthor(name.author, search.author) !== 'no')) : found;
  }

  async alike(id: string, ask: Ask): Promise<Found[]> {
    const found = (await ask.json<Analog[]>(`${API}/work/${id}/analogs`)) ?? [];
    return found.slice(0, 12).map((work) => ({
      id: String(work.work_id),
      names: namesOf(work.name, work.autor1_name, work.rusname, work.autor1_rusname),
      languages: ['ru'],
      year: Number(work.year) || null,
    }));
  }

  private async lookUp(book: Wanted, ask: Ask): Promise<string | null> {
    // Its own language finds most, so the Russian title goes first.
    const names = [...book.names].sort((a, b) => Number(isRussian(b)) - Number(isRussian(a)));
    for (const { title, author } of searchedBy(names)) {
      const found = theBook(book, await this.works(`${title} ${author}`, ask));
      if (found) return found.id;
    }
    return null;
  }

  private async works(words: string, ask: Ask): Promise<Found[]> {
    const works = (await ask.json<SearchWork[]>(link(`${API}/search-works`, { q: words, page: '1', onlymatches: '1' }))) ?? [];
    return works
      .filter((work) => BOOKS.has(work.name_eng ?? ''))
      .map((work) => ({
        id: String(work.work_id),
        names: [
          ...namesOf(work.name, work.all_autor_name, work.rusname, work.all_autor_rusname),
          ...(work.altname ?? '')
            .split(';')
            .flatMap((title) => (title.trim() ? [{ title: title.trim(), author: work.all_autor_rusname ?? '' }] : [])),
        ],
        year: Number(work.year) || null,
        languages: work.rusname ? ['ru'] : [],
        ...ratingOf([work.midmark_by_weight].flat()[0], work.markcount),
        address: `https://fantlab.ru/work${work.work_id}`,
      }));
  }

  /** Kept for a while, as its other books are often asked next. */
  private saga(id: string, ask: Ask): Promise<Work | null> {
    const saga = this.sagas.get(id) ?? ask.json<Work>(`${API}/work/${id}/extended`);
    if (this.sagas.size >= MOST_SAGAS) this.sagas.clear();
    this.sagas.set(id, saga);
    saga.catch(() => this.sagas.delete(id));
    return saga;
  }
}

/** The series of a book, and its place among the main ones there. Null when the cycle has no name at all. */
function seriesIn(saga: Work, work: Number_): Found['series'] {
  const all = mainBooksOf(saga);
  const cycle = all.find((each) => Number(each.id) === Number(work))?.cycle;
  const nearest = cycle && isUniverse(all) ? cycle : null;
  const { work_name: name, work_name_orig: original } = nearest ?? saga;
  const place = all.filter((each) => !nearest || each.cycle === nearest).findIndex((each) => Number(each.id) === Number(work));
  // Many cycles have no Russian name.
  return name || original ? { name: name || original!, original, number: place + 1 || null } : null;
}

/** The books of one series stand in the order they came out. One may have been added later; more mean several series together. */
function isUniverse(books: readonly MainBook[]): boolean {
  const years = books.flatMap((book) => Number(book.year) || []);
  return years.filter((year, at) => year < years[at - 1]).length > 1;
}

interface MainBook {
  id: Number_;
  year?: Number_;
  /** The cycle right around it, when that isn't the widest one. */
  cycle?: Child;
}

/** What is beside a series, such as a story or a side cycle, isn't one of its main books. */
function mainBooksOf(saga: Work): MainBook[] {
  let beside = Infinity;
  let around: Child[] = [];
  const books: MainBook[] = [];
  for (const child of saga.children ?? []) {
    const deep = Number(child.deep);
    if (deep > beside) continue;
    beside = Number(child.plus) ? deep : Infinity;
    around = around.filter((each) => Number(each.deep) < deep);
    if (Number(child.plus)) continue;
    if (['novel', 'story'].includes(child.work_type_name ?? '')) books.push({ id: child.work_id, year: child.work_year, cycle: around.at(-1) });
    else if (child.work_type_name === 'cycle') around.push(child);
  }
  return books;
}

/** The original name first, when there is one. */
function namesOf(title?: string, author?: string, russian?: string, russianAuthor?: string): Name[] {
  const original = title ? [{ title, author: author || russianAuthor || '' }] : [];
  return [...original, ...(russian ? [{ title: russian, author: russianAuthor || author || '', language: 'ru' }] : [])];
}

function foundOf(work: Work): Found {
  const writers = (work.authors ?? []).filter((author) => author.type === 'autor');
  const [russian, original] = [writers.map((author) => author.name ?? ''), writers.map((author) => author.name_orig || author.name || '')].map(
    (all) => all.filter(Boolean).join('; '),
  );
  const language = languageOf(work.lang_code);
  const names = namesOf(work.work_name_orig, original, work.work_name, russian).map((name, at) => ({
    language,
    ...name,
    ...(at === 0 && !name.language ? { language } : {}),
  }));
  const translated = (work.translations ?? []).flatMap(({ lang_code, translations }) =>
    (translations ?? []).flatMap(({ titles }) =>
      (titles ?? []).flatMap(({ title }) => (title ? [{ title, author: russian, language: languageOf(lang_code) }] : [])),
    ),
  );
  const image = work.image ? new URL(work.image, 'https://fantlab.ru').href : null;
  return {
    id: String(work.work_id),
    names: [...names, ...translated, ...(work.work_name_alts ?? []).filter(Boolean).map((title) => ({ title, author: russian }))],
    authors: writers.flatMap((author) => [author.name, author.name_orig].flatMap((name) => name || [])),
    language,
    languages: [...(language ? [language] : []), ...(work.translations ?? []).flatMap((each) => languageOf(each.lang_code) ?? [])],
    year: Number(work.work_year) || null,
    genres: genresIn(work.classificatory?.genre_group?.find((group) => Number(group.genre_group_id) === 1)?.genre ?? []),
    text: work.work_description ? { language: 'ru', text: plain(work.work_description) } : null,
    cover: image,
    ...ratingOf(work.rating?.rating, work.rating?.voters),
    address: `https://fantlab.ru/work${work.work_id}`,
  };
}

function ratingOf(rating?: Number_, voters?: Number_): Pick<Found, 'value' | 'outOf' | 'ratings'> {
  const ratings = Number(voters) || 0;
  return ratings > 0 && Number(rating) > 0 ? { value: Number(rating), outOf: 10, ratings } : {};
}

function genresIn(genres: readonly Genre[]): string[] {
  return [...genres].sort((a, b) => Number(b.percent) - Number(a.percent)).flatMap((genre) => [genre.label ?? '', ...genresIn(genre.genre ?? [])]);
}

/** Its texts carry links and marks of its own. */
const plain = (text: string) => text.replace(/<[^>]+>|\[\/?[a-z]+[^\]]*\]|\r/gi, '').trim();
const isRussian = (name: Name) => /\p{Script=Cyrillic}/u.test(name.title);
