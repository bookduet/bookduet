import { withoutItsValues } from './without-its-values';

describe('An error of the database', () => {
  it.each([
    [Object.assign(new Error('params: my secret'), { cause: { code: '22P05' } }), 'Could not be kept: 22P05'],
    [new Error('my secret'), 'Could not be kept: no answer from the database'],
  ])('is told without what was to be kept', async (error, message) => {
    const told = await withoutItsValues(Promise.reject(error)).catch((one: Error) => one);
    expect(told).toEqual(new Error(message));
    expect((told as Error).cause).toBeUndefined();
  });

  it('is nothing to talk about when there is none', async () => {
    expect(await withoutItsValues(Promise.resolve(3))).toBe(3);
  });
});
