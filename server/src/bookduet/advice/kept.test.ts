import { Kept } from './kept';

describe('Answers that are kept', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('are given again for ten minutes', async () => {
    const [kept, ask] = [new Kept(), vi.fn(() => Promise.resolve('an answer'))];
    expect(await kept.get(['a', 1], ask)).toBe('an answer');
    await kept.get(['a', 1], ask);
    expect(ask).toHaveBeenCalledOnce();
    await kept.get(['a', 2], ask);
    expect(ask).toHaveBeenCalledTimes(2);
    vi.advanceTimersByTime(10 * 60_000);
    await kept.get(['a', 1], ask);
    expect(ask).toHaveBeenCalledTimes(3);
  });

  it('are not kept when there was none', async () => {
    const kept = new Kept();
    await expect(kept.get('a', () => Promise.reject(new Error('no')))).rejects.toThrow('no');
    expect(await kept.get('a', () => Promise.resolve(1))).toBe(1);
  });

  it('make room for new ones, the oldest first', async () => {
    const [kept, ask] = [new Kept(), vi.fn(() => Promise.resolve(0))];
    for (let question = 0; question <= 200; question++) await kept.get(question, ask);
    ask.mockClear();
    await kept.get(200, ask);
    expect(ask).not.toHaveBeenCalled();
    await kept.get(0, ask);
    expect(ask).toHaveBeenCalledOnce();
  });
});
