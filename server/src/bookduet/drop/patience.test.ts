import { Patience } from './patience';

const MINUTE = 60_000;

describe('Patience', () => {
  it('waits twice as long after each failure, up to an hour', () => {
    const patience = new Patience<string>();
    const waits: number[] = [];
    let now = 0;
    for (let times = 0; times < 9; times++) {
      patience.failed('a book', now);
      const failedAt = now;
      while (!patience.mayTry('a book', now)) now += MINUTE;
      waits.push((now - failedAt) / MINUTE);
    }
    expect(waits).toEqual([1, 2, 4, 8, 16, 32, 60, 60, 60]);
  });

  it('starts anew once it worked, and makes no other book wait', () => {
    const patience = new Patience<string>();
    patience.failed('a book', 0);
    patience.failed('a book', MINUTE);
    expect(patience.mayTry('another', MINUTE)).toBe(true);
    patience.done('a book');
    expect(patience.mayTry('a book', MINUTE)).toBe(true);
    patience.failed('a book', MINUTE);
    expect([patience.mayTry('a book', 2 * MINUTE - 1), patience.mayTry('a book', 2 * MINUTE)]).toEqual([false, true]);
  });
});
