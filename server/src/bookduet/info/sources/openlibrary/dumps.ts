import type { Ask } from '../../info-source';

const DATA = 'https://openlibrary.org/data';
// 444,015 ratings of these months, 41% of all, are 96% exactly four stars and mostly for books nobody else rated.
const BURST = { from: '2026-05-15', to: '2026-09-15' };

export type Counts = Map<number, { sum: number; ratings: number; readers: number }>;

const numberOf = (line: string) => Number(/^\/works\/OL(\d+)W\t/.exec(line)?.[1] ?? 0);

/** Adds up the monthly files: every rating, and who has the rated books on a shelf. */
export async function countDumps(ask: Pick<Ask, 'lines'>): Promise<Counts> {
  const counts: Counts = new Map();
  for await (const line of ask.lines(`${DATA}/ol_dump_ratings_latest.txt.gz`)) {
    const [id, [, , stars, date]] = [numberOf(line), line.split('\t')];
    const rating = Number(stars);
    if (!id || !(rating >= 1 && rating <= 5) || (date >= BURST.from && date <= BURST.to)) continue;
    const count = counts.get(id) ?? { sum: 0, ratings: 0, readers: 0 };
    counts.set(id, { ...count, sum: count.sum + rating, ratings: count.ratings + 1 });
  }
  // Tens of millions of lines: only those of rated books are kept.
  for await (const line of ask.lines(`${DATA}/ol_dump_reading-log_latest.txt.gz`)) {
    const count = counts.get(numberOf(line));
    if (count) count.readers++;
  }
  return counts;
}
