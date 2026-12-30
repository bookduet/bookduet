import type { Readable } from 'stream';

import { dayOf } from '../../files/cells';
import type { Columns, Row } from '../../files/table';
import type { HistoryFormat } from '../format';
import { KindleBooks } from './books';
import { Clippings } from './clippings';

/** Amazon has begun to put thousands of them in one file. */
const LARGEST_RIGHT = 2 ** 24;
const NOT_BOOKS = /Kindle.*(User.s Guide|Dictionary)|Oxford Dictionary/i;
/** Not what was borrowed, and not the dictionaries that come with a device. */
const BOUGHT = ['', 'Purchase', 'Gift', 'PreOrder'];

/**
 * The Kindle part of the file Amazon sends, whole or one table of it, or "My Clippings.txt" from the device. A table is
 * known by its columns: the names of the files change every few years, and with the country.
 */
export const kindle: HistoryFormat = {
  id: 'kindle',
  buys: true,
  begin: () => {
    const books = new KindleBooks();
    const clippings = new Clippings();
    return {
      table: (columns) => takerOf(columns, books),
      other: (path, kind) => {
        if (kind === '.txt') return (content) => clippings.read(content);
        return kind === '.json' && /ownership/i.test(path) ? (content) => readRights(content, books) : undefined;
      },
      found: () => {
        const clipped = clippings.found();
        if (books.isEmpty && clipped.length === 0) return null;
        return [...books.found().filter(({ title }) => title && !NOT_BOOKS.test(title)), ...clipped];
      },
    };
  },
};

function takerOf(columns: Columns, books: KindleBooks): ((row: Row) => void) | undefined {
  const book = (row: Row, column = 'ASIN') => (row.at(column) ? books.book(row.at(column)) : undefined);
  if (columns.has('asin_date_and_content_type')) return (row) => finished(row, books);
  // Other tables with an active_ASIN say which book was on the screen when something was counted.
  if (columns.has('file_auto_marked_as_read', 'created_timestamp')) {
    return (row) => book(row, 'file_auto_marked_as_read')?.finished(dayOf(row.at('created_timestamp')));
  }
  if (columns.has('ASIN', 'total_reading_millis')) {
    return (row) =>
      books.time.onDevice(
        row.at('ASIN'),
        row.at('start_timestamp'),
        row.at('end_timestamp'),
        row.at('total_reading_millis'),
        row.at('number_of_page_flips'),
      );
  }
  if (columns.has('total_reading_milliseconds')) {
    return (row) => {
      book(row)?.named(row.at('product_name'));
      books.time.inInsights(row.at('ASIN'), row.at('start_time'), row.at('end_time'), row.at('total_reading_milliseconds'));
    };
  }
  if (columns.has('ASIN', 'narration_duration_in_seconds')) {
    return (row) => books.time.narrated(row.at('ASIN'), row.at('created_timestamp'), row.at('narration_duration_in_seconds'));
  }
  if (columns.has('DocumentId', 'Title')) {
    return (row) => book(row, 'DocumentId')?.named(row.at('Title')).by(row.at('DocumentProvider'));
  }
  // The library, its authors and genres, and the places kept between devices.
  if (columns.has('ASIN', 'Product Name') && !columns.has('Order Place Date') && !columns.has('Audio Type')) {
    return (row) => book(row)?.named(row.at('Product Name')).about(row);
  }
  return undefined;
}

/** "B00ABCDE12_2021-03-04_EBOK_MANUAL": the day the reader or the device said "finished". */
function finished(row: Row, books: KindleBooks): void {
  const [asin, day] = row.at('asin_date_and_content_type').split('_');
  if (day !== undefined) books.book(asin).named(row.at('product_name')).finished(dayOf(day));
}

interface Right {
  resource?: Record<string, unknown>;
  rights?: { rightStatus?: unknown; origin?: { originType?: unknown } }[];
}

/** One small file for each thing the reader ever got from Amazon, books and others. */
async function readRights(content: Readable, books: KindleBooks): Promise<void> {
  const chunks: Buffer[] = [];
  let length = 0;
  for await (const chunk of content as AsyncIterable<Buffer>) {
    chunks.push(chunk);
    length += chunk.length;
    if (length > LARGEST_RIGHT) return;
  }
  let root: unknown;
  try {
    root = JSON.parse(
      Buffer.concat(chunks)
        .toString('utf8')
        .replace(/^\uFEFF/, ''),
    );
  } catch {
    // One of thousands is broken, or made to harm: the others are still good.
    return;
  }
  for (const right of Array.isArray(root) ? (root as unknown[]) : [root]) if (isObject(right)) readRight(right, books);
}

const isObject = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null && !Array.isArray(value);
const textIn = (value: unknown) => (typeof value === 'string' ? value : '');

function readRight({ resource, rights }: Right, books: KindleBooks): void {
  if (!isObject(resource)) return;
  const asin = textIn(resource.ASIN) || textIn(resource.asin);
  if (!asin || resource.resourceType !== 'KindleEBook') return;
  const isBought = (Array.isArray(rights) ? rights : [])
    .filter(isObject)
    .some(({ rightStatus = 'Active', origin }) => rightStatus === 'Active' && BOUGHT.includes(isObject(origin) ? textIn(origin.originType) : ''));
  const book = books.book(asin).named(textIn(resource['Product Name']) || textIn(resource.productName));
  book.isBought ||= isBought;
}
