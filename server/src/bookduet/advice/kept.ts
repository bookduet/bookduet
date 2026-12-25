/** Answers that take the database a while and change slowly, kept for ten minutes. */
export class Kept {
  private static readonly KEEP = 10 * 60_000;
  private static readonly MOST = 200;
  private readonly answers = new Map<string, { until: number; what: Promise<unknown> }>();

  /** The last answer to the same question, or a new one. */
  get<T>(question: unknown, ask: () => Promise<T>): Promise<T> {
    const key = JSON.stringify(question);
    const there = this.answers.get(key);
    if (there && there.until > Date.now()) return there.what as Promise<T>;
    this.answers.delete(key);
    const [oldest] = this.answers.keys();
    if (this.answers.size >= Kept.MOST) this.answers.delete(oldest);
    const what = ask();
    this.answers.set(key, { until: Date.now() + Kept.KEEP, what });
    what.catch(() => this.answers.delete(key));
    return what;
  }
}
