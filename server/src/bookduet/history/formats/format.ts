import type { Readable } from 'stream';

import type { FoundPast } from '../files/found';
import type { Columns, Row } from '../files/table';

/**
 * One way a reading history can come in as a file: one in each file of this folder, listed in formats.ts. Every format
 * is shown every file, and takes what is its own.
 */
export interface HistoryFormat {
  /** Never changes: it is in the database, and in that of the phones. */
  id: string;
  /** Whether a book in it that was never opened was bought. Other histories have lists of wishes instead. */
  buys: boolean;
  begin: () => Reading;
}

export interface Reading {
  /** Who gets the rows of a table with these columns. */
  table?: (columns: Columns) => ((row: Row) => void) | undefined;
  /** Who reads a file that is no table. */
  other?: (path: string, kind: string) => ((content: Readable) => Promise<void>) | undefined;
  /** The books, when everything was shown. Null when nothing was its own. */
  found: () => FoundPast[] | null;
}

/** For a history that is one table with these columns. */
export function oneTable(columns: readonly string[], keep: (books: FoundPast[], row: Row) => void): () => Reading {
  return () => {
    let books: FoundPast[] | null = null;
    return {
      table: (there) => {
        if (!there.has(...columns)) return undefined;
        const into = (books ??= []);
        return (row) => keep(into, row);
      },
      found: () => books,
    };
  };
}
