import type { DropReason } from '@bookorbit/types';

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
