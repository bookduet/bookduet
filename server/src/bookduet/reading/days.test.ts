import { byDay, dayAt, isZone, streakIn, Zone, type Part, type Sitting } from './days';

const HOUR = 3_600_000;
const at = (text: string) => Date.parse(text);
const sitting = (from: string, to: string, more: Partial<Sitting> = {}): Sitting => ({
  ...{ book: 'w1', source: 'here', startedAt: at(from), endedAt: at(to), millis: at(to) - at(from), heard: false },
  ...more,
});

describe("The reader's days", () => {
  it('are those of where they live', () => {
    const late = at('2026-12-18T20:30:00Z');
    expect(new Zone('Europe/London').dayOf(late)).toBe('2026-12-18');
    expect(new Zone('Asia/Tokyo').dayOf(late)).toBe('2026-12-19');
    expect(new Zone('Asia/Kolkata').dayOf(at('2026-12-18T18:29:00Z'))).toBe('2026-12-18');
    expect(new Zone('Asia/Kolkata').dayOf(at('2026-12-18T18:30:00Z'))).toBe('2026-12-19');
    expect([isZone('Europe/London'), isZone('Nowhere/Land')]).toEqual([true, false]);
  });

  it('end at midnight also when the clocks are changed', () => {
    const london = new Zone('Europe/London');
    // 25 hours: summer time ended that night.
    expect(london.nextDay(at('2026-10-24T23:00:00Z'))).toBe(at('2026-10-26T00:00:00Z'));
    // 23 hours.
    expect(london.nextDay(at('2026-03-29T00:00:00Z'))).toBe(at('2026-03-29T23:00:00Z'));
  });

  it('share a sitting that goes past midnight', () => {
    const night = sitting('2026-12-18T23:00:00Z', '2026-12-19T02:00:00Z', { millis: 1.5 * HOUR, pages: 30 });
    expect(byDay([night], new Zone('Europe/London')).map(({ day, millis, pages }) => [day, millis, pages])).toEqual([
      ['2026-12-18', 0.5 * HOUR, 10],
      ['2026-12-19', HOUR, 20],
    ]);
    expect(byDay([sitting('2026-12-18T10:00:00Z', '2026-12-18T11:00:00Z')], new Zone('UTC'))[0]).not.toHaveProperty('pages');
  });
});

describe('Days in a row', () => {
  // As the app's HabitTest. In December 2026 the 7th, 14th and 21st are Mondays.
  const day = (number: number, minutes = 30): Part => ({
    ...sitting('2026-12-01T20:00:00Z', '2026-12-01T21:00:00Z'),
    day: dayOf(number),
    millis: minutes * 60_000,
  });
  const dayOf = (number: number) => `2026-12-${String(number).padStart(2, '0')}`;
  const of = (days: number[], today: number) =>
    Object.values(
      streakIn(
        days.map((each) => day(each)),
        dayOf(today),
      ),
    );

  it('may miss two days a week, not three', () => {
    expect(of([7, 9, 11, 12, 13], 13)).toEqual([5, 5]);
    expect(of([7, 9, 11, 13], 13)).toEqual([1, 3]);
    expect(of([10, 11, 16, 17], 17)).toEqual([4, 4]);
    expect(of([3, 10, 12, 13], 13)).toEqual([3, 3]);
  });

  it('go on while today is not over', () => {
    expect(of([14, 15, 16], 19)).toEqual([3, 3]);
    expect(of([14, 15, 16], 20)).toEqual([0, 3]);
    expect(of([], 20)).toEqual([0, 0]);
  });

  it('count from five minutes, over all sittings of a day', () => {
    expect(streakIn([day(1, 3), day(1, 2), day(2, 4)], dayOf(2))).toEqual({ now: 1, best: 1 });
    expect(streakIn([day(1), { ...day(1), day: dayAt(200_000) }], dayAt(200_000))).toEqual({ now: 1, best: 1 });
  });
});
