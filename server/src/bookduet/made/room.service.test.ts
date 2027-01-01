import { RoomService } from './room.service';

/** Books that were made, each with one chapter of twenty sentences, and whose sound is there up to [kept]. */
function world(...books: { voice: string; looked: boolean; kept: number; state?: string; mute?: number[] }[]) {
  const rows = books.map(({ mute, ...book }, id) => ({
    id,
    userId: 1,
    book: null,
    chapters: [{ sentences: 20, made: 20, mute }],
    state: 'Ready',
    ...book,
  }));
  const lost = vi.fn(() => Promise.resolve());
  const makeRoom = vi.fn(() => Promise.resolve());
  const stresses = { canAsk: true };
  const texts = (id: number) => Array.from({ length: 20 }, (_, at) => `${id} ${at}`);
  const service = new RoomService(
    { all: () => Promise.resolve(rows), toldIn: (id: number) => Promise.resolve(texts(id)), lost } as never,
    {
      isStressed: (voice: string) => voice === 'anna',
      kept: (_: string, sentences: string[]) => Promise.resolve(sentences.map((_, at) => at < rows[Number(sentences[0].split(' ')[0])].kept)),
    } as never,
    { get: () => Promise.resolve({ gigabytes: 2 }) } as never,
    { makeRoom } as never,
    { of: () => Promise.resolve((text: string) => text) } as never,
    stresses as never,
  );
  return { service, lost, makeRoom, stresses };
}

describe('RoomService', () => {
  it('finds the books that lost more than a few sentences to the space', async () => {
    const { service, lost, makeRoom } = world({ voice: 'sam', looked: false, kept: 18 }, { voice: 'sam', looked: false, kept: 17 });
    await service.everyDay();
    expect(makeRoom).toHaveBeenCalledWith(2e9);
    expect(lost.mock.calls).toEqual([[1, 0, 17]]);
  });

  it('misses no sentence that nobody can say', async () => {
    const mute = [16, 17, 18, 19];
    const { service, lost } = world({ voice: 'sam', looked: false, kept: 16, mute }, { voice: 'sam', looked: false, kept: 13, mute });
    await service.everyDay();
    expect(lost.mock.calls).toEqual([[1, 0, 13]]);
  });

  it('leaves a book alone whose words are still to be looked at', async () => {
    const { service, lost, stresses } = world(
      { voice: 'anna', looked: false, kept: 0 },
      { voice: 'anna', looked: true, kept: 0 },
      // Only ready ones are looked at.
      { voice: 'anna', looked: false, kept: 0, state: 'Stopped' },
    );
    await service.everyDay();
    expect(lost.mock.calls).toEqual([
      [1, 0, 0],
      [2, 0, 0],
    ]);
    stresses.canAsk = false;
    await service.everyDay();
    expect(lost).toHaveBeenCalledTimes(5);
  });
});
