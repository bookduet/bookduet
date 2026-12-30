import { SiteProblem, type Ask } from '../../info/info-source';
import { starsOf } from '../files/cells';
import { found, type FoundPast } from '../files/found';
import { keepBook } from '../files/limits';
import type { HistoryAccount } from './account';

const API = 'https://api.fantlab.ru';
const PROFILE = /fantlab\.(?:ru|org)\/user(\d+)/i;
const ONE_PAGE = 200;
const MOST_PAGES = 250;

/** Numbers come as numbers or as text, and what is missing as null or as nothing. */
type Said = Record<string, unknown>;
const textOf = (said: Said, name: string) => (['string', 'number'].includes(typeof said[name]) ? String(said[name]).trim() : '');

/** The ratings on a public profile, through the site's own API: github.com/FantLab/FantLab-API. */
export const fantlab: HistoryAccount = {
  id: 'fantlab',
  isPublic: true,
  find: async (name, ask) => {
    const id = PROFILE.exec(name)?.[1] ?? (await idOf(name.trim(), ask));
    const reader = id && (await ask.json<Said>(`${API}/user/${id}`));
    const login = reader && textOf(reader, 'login');
    return login ? { id, name: login, books: Number(textOf(reader, 'markcount')) || 0 } : null;
  },
  read: async (ask, id) => {
    const books: FoundPast[] = [];
    for (let page = 1; page <= MOST_PAGES; page++) {
      const answer = await ask.json<{ items?: Said[] }>(`${API}/user/${encodeURIComponent(id)}/marks?page=${page}&sort=date`);
      if (!answer) break;
      if (!Array.isArray(answer.items)) throw new SiteProblem('broken', 'no list of marks');
      for (const mark of answer.items) keepBook(books, bookOf(mark));
      if (answer.items.length < ONE_PAGE) break;
    }
    return books;
  },
};

async function idOf(login: string, ask: Ask): Promise<string | null> {
  const answer = await ask.json<Said>(`${API}/userlogin?usersearch=${encodeURIComponent(login)}`);
  const id = answer ? textOf(answer, 'user_id') : '';
  return /^[1-9]\d*$/.test(id) ? id : null;
}

/** The day a mark was given is the only one there is, and mostly not the day the book was finished. */
function bookOf(mark: Said): FoundPast {
  return found({
    title: textOf(mark, 'work_name') || textOf(mark, 'work_name_orig'),
    author: textOf(mark, 'work_author') || textOf(mark, 'work_author_orig'),
    finished: true,
    stars: starsOf(textOf(mark, 'mark'), 10),
    kinds: [textOf(mark, 'work_type')].filter(Boolean),
  });
}
