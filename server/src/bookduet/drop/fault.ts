import type { DropReason } from '@bookorbit/types';

import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';

export const EVENT = 'bookduet.drop';

/** What the owner of the server can put right, unlike the faults that only the log knows. */
export class DropFault extends Error {
  constructor(
    readonly why: DropReason,
    message: string,
  ) {
    super(message);
  }
}

export const reasonOf = (error: unknown): DropReason | null => (error instanceof DropFault ? error.why : null);

export const causeOf = (error: unknown) =>
  `errorClass=${error instanceof Error ? error.name : 'Error'} error="${sanitizeLogValue(error instanceof Error ? error.message.slice(0, 200) : String(error))}"`;
