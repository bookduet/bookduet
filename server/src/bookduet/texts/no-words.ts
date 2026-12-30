import type { WhyNotMade } from '@bookorbit/types';

/** Why no voice can read a book. The [cause] is for the log. */
export class NoWords extends Error {
  readonly durationMs: number;

  constructor(
    readonly why: Exclude<WhyNotMade, 'format'>,
    { cause, durationMs = 0 }: ErrorOptions & { durationMs?: number } = {},
  ) {
    super(why, { cause });
    this.name = 'NoWords';
    this.durationMs = durationMs;
  }
}
