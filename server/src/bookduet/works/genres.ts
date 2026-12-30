import { normalizeTitleText } from '../../common/text-match/title-match';

// One list of genres for every site and both languages: without it "Фантастика" and "Science Fiction" are two.

interface Genre {
  id: string;
  en: string;
  ru: string;
  /** How sites and readers write it, beside its two names. */
  also: RegExp;
}

// The first that fits wins, so the narrower ones come first.
const GENRES: Genre[] = [
  {
    id: 'historical',
    en: 'Historical fiction',
    ru: 'Исторический роман',
    also: /\bhistorical (fiction|novel|romance)|fiction historical|историческ\S* (роман|проз|приключ)/,
  },
  { id: 'magical', en: 'Magical realism', ru: 'Магический реализм', also: /magic\S* realism|магическ\S* реализм/ },
  {
    id: 'science-fiction',
    en: 'Science fiction',
    ru: 'Фантастика',
    also: /science fiction|\bsci fi\b|\bsf\b|cyberpunk|space opera|dystopia|фантастик|киберпанк|космоопер|антиутопи/,
  },
  { id: 'fantasy', en: 'Fantasy', ru: 'Фэнтези', also: /fantasy|fantastic fiction|фэнтези|фентези/ },
  { id: 'horror', en: 'Horror', ru: 'Ужасы', also: /horror|scary|ghost stor|(?:^| )страшн|ужас|хоррор|мистик/ },
  { id: 'crime', en: 'Crime', ru: 'Детективы', also: /detective|mystery|crime|\bnoir\b|детектив|криминал/ },
  { id: 'thriller', en: 'Thriller', ru: 'Триллеры', also: /thriller|suspense|espionage|\bspy\b|триллер|боевик|шпионск/ },
  { id: 'romance', en: 'Romance', ru: 'Любовные романы', also: /romance|love stor|любовн/ },
  {
    id: 'children',
    en: 'Children',
    ru: 'Детские книги',
    also: /children|juvenile|picture book|fairy tale|детск\S* (книг|литератур|проз)|для детей|сказк/,
  },
  { id: 'young-adult', en: 'Young adult', ru: 'Для подростков', also: /young adult|teen|подрост/ },
  { id: 'comics', en: 'Comics', ru: 'Комиксы', also: /comic|graphic novel|manga|комикс|манга/ },
  { id: 'poetry', en: 'Poetry', ru: 'Поэзия', also: /poetry|poems|поэзи|стихи|стихотворени/ },
  { id: 'plays', en: 'Plays', ru: 'Пьесы', also: /\bplays?\b|drama|театр|драматург|пьес/ },
  { id: 'humour', en: 'Humour', ru: 'Юмор', also: /humou?r|\bfunny\b|satire|comedy|юмор|(?:^| )смешн|сатир/ },
  { id: 'adventure', en: 'Adventure', ru: 'Приключения', also: /adventure|sea stor|приключен/ },
  { id: 'biography', en: 'Biography and memoirs', ru: 'Биографии и мемуары', also: /biograph|memoir|autobiog|биограф|мемуар/ },
  { id: 'psychology', en: 'Psychology', ru: 'Психология', also: /psychology|self help|психологи|саморазвит/ },
  { id: 'philosophy', en: 'Philosophy', ru: 'Философия', also: /philosoph|философи/ },
  { id: 'religion', en: 'Religion', ru: 'Религия', also: /religio|spiritual|theology|религи|православ/ },
  { id: 'business', en: 'Business', ru: 'Бизнес', also: /business|economics|management|finance|бизнес|экономик|маркетинг/ },
  { id: 'computing', en: 'Computing', ru: 'Компьютеры', also: /computer|programming|software|программирован|компьютер/ },
  {
    id: 'science',
    en: 'Science',
    ru: 'Наука',
    also: /popular science|\bscience\b|physics|biology|mathematics|научпоп|научно популярн|физик|биологи|математик/,
  },
  { id: 'history', en: 'History', ru: 'История', also: /\bhistory\b|world war|истори\S*$/ },
  { id: 'travel', en: 'Travel', ru: 'Путешествия', also: /travel|путешеств/ },
  { id: 'cooking', en: 'Cooking', ru: 'Кулинария', also: /cook|recipes|кулинар|рецепт/ },
  { id: 'art', en: 'Art', ru: 'Искусство', also: /\bart\b|\barts\b|music|photography|искусств|музык/ },
  { id: 'classics', en: 'Classics', ru: 'Классика', also: /classic|классик|классическ/ },
  {
    id: 'fiction',
    en: 'Fiction',
    ru: 'Современная проза',
    also: /literary fiction|contemporary fiction|general fiction|современн\S* (проз|русск|зарубеж)/,
  },
];

export const GENRE_IDS = GENRES.map((genre) => genre.id);

/** The genre a site's or a reader's word stands for. */
export function genreOf(word: string): string | null {
  const plain = normalizeTitleText(word);
  if (!plain) return null;
  const named = GENRES.find((genre) => genre.id === word || normalizeTitleText(genre.en) === plain || normalizeTitleText(genre.ru) === plain);
  return (named ?? GENRES.find((genre) => genre.also.test(plain)))?.id ?? null;
}

/** Every genre named somewhere in a sentence. */
export function genresIn(text: string): string[] {
  let plain = normalizeTitleText(text);
  return GENRES.filter(({ en, ru, also }) => {
    const names = [en, ru].map((name) => `(?:^| )${normalizeTitleText(name)}(?= |$)`);
    // What named one genre doesn't name another: science fiction is no science.
    const rest = plain.replace(new RegExp([...names, also.source].join('|'), 'g'), ' ');
    const isNamed = rest !== plain;
    plain = rest;
    return isNamed;
  }).map((genre) => genre.id);
}

/** At most [most], in the order a site gives them, which is by weight. */
export function genresOf(words: readonly string[] = [], most = 5): string[] {
  return [...new Set(words.flatMap((word) => genreOf(word) ?? []))].slice(0, most);
}

export function genreName(id: string, language?: string | null): string {
  const genre = GENRES.find((each) => each.id === id);
  return (language === 'ru' ? genre?.ru : genre?.en) ?? id;
}

/** What the app says otherwise than we do. */
const IN_APP: Record<string, string> = { biography: 'Biography', children: "Children's books", cooking: 'Cookery', fiction: 'Contemporary fiction' };

/** What the app calls this genre: a reader's own word for one stays as it is. */
export const nameInApp = (id: string): string => IN_APP[id] ?? genreName(id);

/** The genre that has exactly this name here or in the app, and else the name: "Cyberpunk" is more than science fiction. */
export function fromApp(name: string): string {
  const plain = normalizeTitleText(name);
  return GENRES.find(({ id, en, ru }) => [en, ru, nameInApp(id)].some((each) => normalizeTitleText(each) === plain))?.id ?? name;
}

/** Nearly every novel is that, so it says little of a book. */
export const VAGUE = 'fiction';

/** What a book is above all. */
export const mainGenre = (genres: readonly string[]): string | undefined => genres.find((genre) => genre !== VAGUE) ?? genres[0];

export const CHILDREN = 'children';
/** Of the books for children, grown-ups read these too. */
const FOR_ALL = ['young-adult', 'classics'];

/** A thicker one that children read, others read too. */
const THICK = 250;

/**
 * Whether only children, and who reads to them, look for this book. Sites say "children" of much that children only can
 * read, but then it is among the last things they say.
 */
export function forChildren({ genres, pages }: { genres: readonly string[]; pages: number | null }): boolean {
  return genres.slice(0, 2).includes(CHILDREN) && (pages ?? 0) < THICK && !genres.some((genre) => FOR_ALL.includes(genre));
}
