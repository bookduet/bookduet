import { genreOf } from '../../works/genres';
import { plainText } from '../same';

// A guess whether a book is for children, which the reader sees and can change. The app has the same in Children.kt, and
// docs/bookduet/rules/history.json has what both must answer.

/** What shops, libraries and readers call books for children: genres, shelves and tags. */
const KINDS = [
  ...['children', 'childrens', 'kids', 'picture book', 'picture books', 'early reader', 'middle grade', 'ages 3', 'ages 6'],
  ...['дет', 'малыш', 'сказк', 'для детей', 'kinderbuch', 'kinderbucher', 'enfants', 'jeunesse'],
].map(plainText);
/** "Детектив" isn't, though it begins like "детские". */
const NOT_KINDS = / детек\S*/g;
/** Many histories name no genre, so the authors most often read to children are here by name. */
const AUTHORS = new Set(
  [
    ...['Julia Donaldson', 'Eric Carle', 'Dr. Seuss', 'Beatrix Potter', 'Enid Blyton', 'Roger Hargreaves', 'Eric Hill', 'Francesca Simon'],
    ...['Jeff Kinney', 'Dav Pilkey', 'David Walliams', 'Mo Willems', 'Maurice Sendak', 'Judith Kerr', 'Lauren Child', 'Oliver Jeffers'],
    ...['Michael Rosen', 'Nick Butterworth', 'Rod Campbell', 'Lucy Cousins', 'Астрид Линдгрен', 'Astrid Lindgren', 'Tove Jansson'],
    ...['Туве Янссон', 'Корней Чуковский', 'Агния Барто', 'Самуил Маршак', 'Николай Носов', 'Сергей Михалков', 'Владимир Сутеев'],
    ...['Эдуард Успенский', 'Виктор Драгунский', 'Борис Заходер', 'Григорий Остер', 'Свен Нурдквист', 'Sven Nordqvist'],
  ].map(plainText),
);
/** What is written for teenagers, which shops keep beside the books for children. */
const TEENS = ['young adult', 'teen', 'подростк'].map(plainText);

/** Whether who reads or likes this genre reads books for children. */
export function isForChildren(genre: string): boolean {
  const isChildrens = genreOf(genre) === 'children' && !TEENS.some((teens) => plainText(genre).includes(teens));
  return looksForChildren('', [genre]) || isChildrens;
}

export function looksForChildren(author: string, kinds: readonly string[]): boolean {
  const isOne = (kind: string) => KINDS.some((word) => ` ${kind}`.replace(NOT_KINDS, '').includes(` ${word}`));
  return AUTHORS.has(plainText(author)) || kinds.map(plainText).some(isOne);
}
