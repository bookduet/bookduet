import { and, eq, inArray, sql, type SQL } from 'drizzle-orm';

import type { ContentFilterRules } from '@bookorbit/types';
import { buildContentFilterClauses } from '../../common/utils/content-filter-sql.utils';
import { books } from '../../db/schema';
import type { Db } from '../db/db';
import { libraryWorks, works } from '../db/schema';

/** The part of the libraries that somebody may see. */
export interface Owned {
  /** Null for all of them. */
  libraryIds: number[] | null;
  contentFilters: ContentFilterRules;
}

export function isSeen({ libraryIds, contentFilters }: Owned, db: Db): SQL {
  return and(
    eq(books.status, 'present'),
    libraryIds ? inArray(books.libraryId, libraryIds) : undefined,
    ...buildContentFilterClauses(contentFilters, db),
  )!;
}

/** The ids of the works that somebody has a book of. */
export const ownedWorks = (owned: Owned, db: Db): SQL => sql`(
  select coalesce(own.same_as, own.id) from ${libraryWorks} l join ${works} own on own.id = l.work_id
  join ${books} on ${books.id} = l.book_id where ${isSeen(owned, db)})`;
