import { NotFoundException, ServiceUnavailableException } from '@nestjs/common';

import { CannotSay } from '../voices/engine';
import type { MadeRepository, Row } from './made.repository';
import { MadeService } from './made.service';

/** Two books of two sentences, and voices that do what a test says. */
function world() {
  const row = (id: number, voice: string) =>
    ({
      id,
      userId: 1,
      key: `book${id}`,
      voice,
      atNight: false,
      state: 'Waiting',
      chapters: [{ title: null, sentences: 2, made: 0 }],
    }) as unknown as Row;
  const rows = [row(1, 'arthur'), row(2, 'anna')];
  const repository = {
    of: () => Promise.resolve(rows),
    next: (_: boolean, but: number | null) => Promise.resolve(rows.find(({ id, state }) => state === 'Waiting' && id !== but)),
    goOn: (_: number, key: string) => Promise.resolve(void (rows.find((each) => each.key === key)!.state = 'Waiting')),
    textOf: (id: number) => Promise.resolve([`${id} one`, `${id} two`]),
    made: (id: number, _: number, count: number) => {
      const one = rows.find((each) => each.id === id && each.state === 'Waiting');
      if (one) one.chapters[0].made = count;
      return Promise.resolve(one ? { atNight: one.atNight } : null);
    },
    end: (id: number) => Promise.resolve(void (rows.find((each) => each.id === id)!.state = 'Ready')),
    stop: (_: number, key: string) => Promise.resolve(void (rows.find((each) => each.key === key)!.state = 'Stopped')),
  };
  const said: string[] = [];
  const voices = {
    isOn: true,
    known: ['arthur', 'anna'],
    problem: null as ((text: string) => Error | undefined) | null,
    areOn: () => Promise.resolve(voices.isOn),
    answers: () => Promise.resolve(),
    knows: (id: string) => voices.known.includes(id),
    has: (id: string) => Promise.resolve(voices.isOn && voices.known.includes(id)),
    say: (_: string, text: string) => {
      const problem = voices.problem?.(text);
      if (problem) return Promise.reject(problem);
      said.push(text);
      return Promise.resolve(Buffer.alloc(0));
    },
  };
  const chosen = { onlyAtNight: false, get: () => Promise.resolve({ onlyAtNight: chosen.onlyAtNight }) };
  const service = new MadeService(repository as unknown as MadeRepository, voices as never, chosen as never);
  const night = vi.spyOn(service, 'isNight').mockReturnValue(false);
  const states = () => rows.map(({ state, chapters }) => [state, chapters[0].made]);
  return { rows, service, voices, chosen, said, night, states };
}

describe('MadeService', () => {
  it('makes one book after the other', async () => {
    const { service, said, states } = world();
    await service.everyMinute();
    expect(said).toEqual(['1 one', '1 two', '2 one', '2 two']);
    expect(states()).toEqual([
      ['Ready', 2],
      ['Ready', 2],
    ]);
  });

  it('keeps a book waiting when the voices were off for that one sentence only', async () => {
    const { service, voices, states } = world();
    let refusals = 1;
    voices.problem = (text) => (text === '1 two' && refusals-- > 0 ? new NotFoundException() : undefined);
    await service.everyMinute();
    expect(states()).toEqual([
      ['Ready', 2],
      ['Ready', 2],
    ]);
  });

  it('stops a book whose voice is gone, and goes on with the next', async () => {
    const { service, voices, states } = world();
    voices.known = ['anna'];
    voices.problem = (text) => (text.startsWith('1') ? new NotFoundException() : undefined);
    await service.everyMinute();
    expect(states()).toEqual([
      ['Stopped', 0],
      ['Ready', 2],
    ]);
  });

  it('skips a sentence that cannot be said, and one that the engine is gone after three times', async () => {
    const { service, voices, said, states } = world();
    voices.problem = (text) => (text === '1 one' ? new CannotSay() : text === '2 one' ? new ServiceUnavailableException() : undefined);
    await service.everyMinute();
    await service.everyMinute();
    expect(states()).toEqual([
      ['Ready', 2],
      ['Waiting', 0],
    ]);
    await service.everyMinute();
    expect(states()[1]).toEqual(['Ready', 2]);
    expect(said).toEqual(['1 two', '2 two']);
  });

  it('stops for the day in the middle of a book when the night is over', async () => {
    const { service, chosen, night, states } = world();
    chosen.onlyAtNight = true;
    await service.everyMinute();
    expect(states()[0]).toEqual(['Waiting', 0]);
    // It looks at the clock before the book, for the book, and after each sentence.
    night.mockReturnValueOnce(true).mockReturnValueOnce(true);
    await service.everyMinute();
    expect(states()[0]).toEqual(['Waiting', 1]);
  });

  it('says that every book waits for the night when the owner wants that', async () => {
    const { service, chosen } = world();
    expect((await service.list(1)).books.map(({ atNight }) => atNight)).toEqual([false, false]);
    chosen.onlyAtNight = true;
    expect((await service.list(1)).books.map(({ atNight }) => atNight)).toEqual([true, true]);
  });

  it('says which book is next, and at night that none waits for the night', async () => {
    const { rows, service, voices, chosen, night } = world();
    const next = async () => (await service.list(1)).books.map(({ isNext }) => !!isNext);
    expect(await next()).toEqual([true, false]);
    let during: boolean[] = [];
    voices.say = async () => ((during = await next()), Buffer.alloc(0));
    rows[1].atNight = true;
    chosen.onlyAtNight = true;
    expect(await next()).toEqual([false, false]);
    night.mockReturnValue(true);
    expect((await service.list(1)).books.map(({ atNight }) => atNight)).toEqual([false, false]);
    rows[0].chapters[0].made = 1;
    voices.problem = null;
    await service['make'](rows[0]);
    expect(during).toEqual([false, true]);
  });

  it('goes on with a book only when its voice is there', async () => {
    const { rows, service, voices } = world();
    rows[0].state = 'Stopped';
    voices.isOn = false;
    await expect(service.goOn(1, 'book1')).rejects.toThrow(NotFoundException);
    await expect(service.goOn(1, 'no such')).rejects.toThrow(NotFoundException);
    expect(rows[0].state).toBe('Stopped');
    voices.isOn = true;
    await service.goOn(1, 'book1');
    await vi.waitFor(() => expect(rows[0].state).toBe('Ready'));
  });

  it('makes nothing when the server is going down', async () => {
    const { service, said } = world();
    service.onModuleDestroy();
    await service.everyMinute();
    expect(said).toEqual([]);
  });

  it('knows the night by the clock of the server', () => {
    const { service, night } = world();
    night.mockRestore();
    expect([0, 1, 6, 7, 12].filter((hour) => service.isNight(new Date(2027, 0, 1, hour)))).toEqual([1, 6]);
  });
});
