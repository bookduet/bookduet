import type { HistoryAccount } from './account';
import { fantlab } from './fantlab';
import { hardcover } from './hardcover';

/** Every site a history can come from without a file. */
export const ACCOUNTS: readonly HistoryAccount[] = [fantlab, hardcover];
