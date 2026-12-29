const FIRST = 60_000;
const LONGEST = 60 * 60_000;

/** Tries again what failed, but ever more seldom: a full disk or a server that starts is no fault of the book. */
export class Patience<K> {
  private readonly waiting = new Map<K, { wait: number; until: number }>();

  mayTry(key: K, now: number): boolean {
    return (this.waiting.get(key)?.until ?? 0) <= now;
  }

  failed(key: K, now: number): void {
    const wait = Math.min((this.waiting.get(key)?.wait ?? FIRST / 2) * 2, LONGEST);
    this.waiting.set(key, { wait, until: now + wait });
  }

  /** It worked, so the next fault is a new one. */
  done(key: K): void {
    this.waiting.delete(key);
  }
}
