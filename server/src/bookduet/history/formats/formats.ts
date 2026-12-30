import { audible } from './audible';
import type { HistoryFormat } from './format';
import { goodreads } from './goodreads';
import { kindle } from './kindle';
import { livelib } from './livelib';
import { storygraph } from './storygraph';

/** Every file a history can come in. A table none of them knows is read by any-table.ts, as the reader says. */
export const FORMATS: readonly HistoryFormat[] = [kindle, audible, goodreads, storygraph, livelib];
