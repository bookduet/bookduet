import { NotFoundException, ServiceUnavailableException } from '@nestjs/common';

import type { Change } from '../stresses/words';
import type { Correct } from '../voices/correcting';
import type { Changed } from '../voices/corrections.service';
import { CannotSay } from '../voices/engine';
import { placed, type Told, textOf } from '../voices/told';
import type { MadeRepository, New, Row } from './made.repository';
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
      book: null,
      state: 'Waiting',
      chapters: [{ title: null, sentences: 2, made: 0 }],
    }) as unknown as Row;
  const rows = [row(1, 'arthur'), row(2, 'anna')];
  const repository = {
    of: () => Promise.resolve(structuredClone(rows)),
    next: (_: boolean, but: number | null, silent: string[]) =>
      Promise.resolve(structuredClone(rows.find(({ id, state, voice }) => state === 'Waiting' && id !== but && !silent.includes(voice)))),
    goOn: (_: number, key: string) => Promise.resolve(void (rows.find((each) => each.key === key)!.state = 'Waiting')),
    textOf: (id: number) => Promise.resolve([`${id} one`, `${id} two`]),
    toldIn: (id: number): Promise<Told[]> => repository.textOf(id),
    chapterOf: async (id: number) => ({ sentences: await repository.textOf(id), paragraphs: null as number[] | null }),
    ask: ({ key, book }: New) =>
      Promise.resolve(
        void Object.assign(
          rows.find((each) => each.key === key)!,
          { book, state: 'Waiting' },
        ),
      ),
    all: () => Promise.resolve(structuredClone(rows)),
    paragraphsOf: () => Promise.resolve(null as (number[] | null)[] | null),
    made: ({ id, book }: Pick<Row, 'id' | 'book'>, _: number, count: number) => {
      const one = rows.find((each) => each.id === id && each.state === 'Waiting' && each.book === book && each.chapters[0].made === count - 1);
      if (one) one.chapters[0].made = count;
      return Promise.resolve(one ? { atNight: one.atNight } : null);
    },
    end: (id: number) => Promise.resolve(void (rows.find((each) => each.id === id)!.state = 'Ready')),
    lost: (id: number, _: number, left: number, then: Row['state']) => {
      const one = rows.find((each) => each.id === id)!;
      one.chapters[0].made = left;
      if (one.state === 'Ready') one.state = then;
      return Promise.resolve();
    },
    unlooked: () => Promise.resolve(structuredClone(rows.filter(({ state, looked }) => state === 'Ready' && !looked))),
    looked: (id: number) => Promise.resolve(void (rows.find((each) => each.id === id)!.looked = true)),
    stop: (_: number, key: string) => Promise.resolve(void (rows.find((each) => each.key === key)!.state = 'Stopped')),
  };
  const said: string[] = [];
  const asMeant = (text: string) => (stresses.told.get(text)?.length ? text.replace('two', 'TWO') : text);
  const voices = {
    isOn: true,
    known: ['arthur', 'anna'],
    problem: null as ((text: string) => Error | undefined) | null,
    areOn: () => Promise.resolve(voices.isOn),
    silent: [] as string[],
    answers: (id: string) => (voices.silent.includes(id) ? Promise.reject(new ServiceUnavailableException()) : Promise.resolve()),
    knows: (id: string) => voices.known.includes(id),
    isStressed: (id: string) => id === 'anna',
    has: (id: string) => Promise.resolve(voices.isOn && voices.known.includes(id)),
    kept: (_: string, all: Told[], correct: Correct) => Promise.resolve(all.map((told) => said.includes(asMeant(correct(textOf(told)))))),
    isFirst: (_: string, told: Told) => typeof told === 'string' || told.at === 0,
    many: 1,
    together: () => Promise.resolve(voices.many),
    asked: [] as [string, boolean][],
    say: (_: string, told: Told, correct: Correct, ahead = false) => {
      const text = asMeant(correct(textOf(told)));
      voices.asked.push([text, ahead]);
      const problem = voices.problem?.(text);
      if (problem) return Promise.reject(problem);
      said.push(text);
      return Promise.resolve(Buffer.alloc(0));
    },
  };
  const chosen = { onlyAtNight: false, get: () => Promise.resolve({ onlyAtNight: chosen.onlyAtNight }) };
  const corrections = {
    listener: (() => undefined) as Changed,
    onChange: (listener: Changed) => void (corrections.listener = listener),
    of: (_: number, book: string | null) => Promise.resolve((text: string) => (book ? text.replace('two', 'second') : text)),
  };
  /** Whoever is asked finds a stress in every "two". */
  const stresses = {
    canAsk: false,
    isSilent: false,
    told: new Map<string, Change[]>(),
    known: (texts: string[]) => Promise.resolve(texts.map((text) => stresses.told.get(text) ?? null)),
    ask: vi.fn((text: string) => {
      if (stresses.canAsk && !stresses.isSilent) stresses.told.set(text, text.endsWith('two') ? [{ at: 2, word: 'two', said: 'TWO' }] : []);
      return Promise.resolve(stresses.told.get(text) ?? null);
    }),
  };
  const service = new MadeService(
    repository as unknown as MadeRepository,
    voices as never,
    chosen as never,
    corrections as never,
    null as never,
    stresses as never,
  );
  const night = vi.spyOn(service, 'isNight').mockReturnValue(false);
  const states = () => rows.map(({ state, chapters }) => [state, chapters[0].made]);
  return { rows, repository, corrections, service, voices, chosen, said, night, states, stresses };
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

  it('asks about the words of a book before it is read, and never again', async () => {
    const { service, stresses, said, rows } = world();
    stresses.canAsk = true;
    await service.everyMinute();
    expect(stresses.ask.mock.calls).toEqual([['2 one'], ['2 two']]);
    expect(said).toEqual(['1 one', '1 two', '2 one', '2 TWO']);
    expect(rows.map(({ state, looked }) => [state, looked])).toEqual([
      ['Ready', true],
      ['Ready', true],
    ]);
  });

  it('makes again what a judge says of a book that was read without one', async () => {
    const { service, stresses, said, rows, states } = world();
    await service.everyMinute();
    said.length = 0;
    Object.assign(stresses, { canAsk: true, isSilent: true });
    await service.everyMinute();
    expect([said, rows[1].looked]).toEqual([[], undefined]);

    stresses.isSilent = false;
    await service.everyMinute();
    expect(said).toEqual(['2 TWO']);
    expect(rows[1].looked).toBe(true);
    expect(states()[1]).toEqual(['Ready', 2]);
  });

  it('makes again also what somebody else has asked about since', async () => {
    const { service, stresses, said, rows } = world();
    await service.everyMinute();
    said.splice(0, 2);
    stresses.canAsk = true;
    for (const text of ['2 one', '2 two']) await stresses.ask(text);
    stresses.ask.mockClear();
    await service.everyMinute();
    expect(stresses.ask).toHaveBeenCalledTimes(1);
    expect(said).toEqual(['2 one', '2 two', '2 TWO']);
    expect(rows[1].looked).toBe(true);
  });

  it('keeps nobody waiting while it asks about a word', async () => {
    const { service, stresses, rows } = world();
    rows[0].state = 'Ready';
    let answer: (told: Change[]) => void = () => undefined;
    stresses.canAsk = true;
    stresses.ask.mockImplementationOnce(() => new Promise((done) => (answer = done)));
    const making = service.everyMinute();
    await vi.waitFor(() => expect(stresses.ask).toHaveBeenCalled());
    await expect(service['alone'](() => Promise.resolve('my turn'))).resolves.toBe('my turn');
    answer([]);
    await making;
    expect(rows[1].state).toBe('Ready');
  });

  it('leaves an old book for a new one, and comes back to it', async () => {
    const { service, stresses, said, rows } = world();
    await service.everyMinute();
    said.length = 0;
    stresses.canAsk = true;
    const { ask } = stresses;
    const asksWell = ask.getMockImplementation()!;
    ask.mockImplementationOnce((text) => {
      Object.assign(rows[0], { state: 'Waiting', chapters: [{ title: null, sentences: 2, made: 0 }] });
      return asksWell(text);
    });
    await service.everyMinute();
    expect(said).toEqual(['1 one', '1 two', '2 TWO']);
    expect(rows[1].looked).toBe(true);
  });

  it('begins as many sentences as the engine reads at once, and counts them one after the other', async () => {
    const { rows, repository, service, voices, states } = world();
    const text = ['a', 'b', 'c', 'd', 'e'];
    rows[0].chapters[0].sentences = text.length;
    rows.pop();
    repository.textOf = () => Promise.resolve(text);
    voices.many = 3;
    const begun: [string, () => void][] = [];
    const kept = new Set<string>();
    const making = new Map<string, Promise<Buffer>>();
    voices.say = (_, sentence) => {
      if (kept.has(sentence)) return Promise.resolve(Buffer.alloc(0));
      const now = making.get(sentence) ?? new Promise<Buffer>((done) => begun.push([sentence, () => (kept.add(sentence), done(Buffer.alloc(0)))]));
      making.set(sentence, now);
      return now;
    };
    const names = () => begun.map(([sentence]) => sentence).join('');
    const all = service.everyMinute();
    await vi.waitFor(() => expect(names()).toBe('abc'));
    begun[1][1]();
    await new Promise((done) => setTimeout(done, 20));
    expect([names(), states()[0]]).toEqual(['abc', ['Waiting', 0]]);
    begun[0][1]();
    await vi.waitFor(() => expect(names()).toBe('abcde'));
    expect(states()[0]).toEqual(['Waiting', 2]);
    for (const at of [2, 3, 4]) begun[at][1]();
    await all;
    expect(states()[0]).toEqual(['Ready', 5]);
  });

  it('begins as many paragraphs as the engine reads at once, when each is read in one go', async () => {
    const { rows, repository, service, voices, states } = world();
    const text = ['a', 'b', 'c', 'd', 'e', 'f'];
    rows[0].chapters[0].sentences = text.length;
    rows.pop();
    repository.toldIn = () => Promise.resolve(placed(text, [2, 1, 3]));
    voices.many = 2;
    const waiting: [string, () => void][] = [];
    voices.say = (_, told) => new Promise<Buffer>((done) => waiting.push([textOf(told), () => done(Buffer.alloc(0))]));
    const asked = () => waiting.map(([sentence]) => sentence).join('');
    const all = service.everyMinute();
    // The first is asked for again when it is its turn.
    await vi.waitFor(() => expect(asked()).toBe('aca'));
    waiting.forEach(([, done]) => done());
    await vi.waitFor(() => expect(asked()).toBe('acab'));
    voices.say = () => Promise.resolve(Buffer.alloc(0));
    waiting[3][1]();
    await all;
    expect(states()[0]).toEqual(['Ready', 6]);
  });

  it('makes again what is read with a corrected word, and what pauses otherwise', async () => {
    const { rows, repository, service, corrections, voices, said, states } = world();
    rows.pop();
    await service.everyMinute();
    repository.toldIn = (id) => repository.textOf(id).then((text) => placed(text, [2]));
    corrections.listener(1, 'two', null);
    await vi.waitFor(() => expect(said).toHaveLength(4));
    await vi.waitFor(() => expect(states()[0]).toEqual(['Ready', 2]));

    voices.kept = (_, all) => Promise.resolve(all.map((told) => typeof told === 'string'));
    const chapters = [{ title: null, sentences: ['1 one', '1 two'], paragraphs: [2] }];
    const book = { title: '', author: '', voice: 'arthur', atNight: false, chapters };
    await service.ask(1, 'book1', book);
    await vi.waitFor(() => expect(said).toHaveLength(6));
    repository.paragraphsOf = () => Promise.resolve([[2]]);
    await vi.waitFor(() => expect(states()[0]).toEqual(['Ready', 2]));
    await service.ask(1, 'book1', book);
    await service.everyMinute();
    expect(said).toHaveLength(6);
  });

  it('leaves out only the sentence that cannot be said, also when several are begun at once', async () => {
    const { service, voices, said, states } = world();
    voices.many = 8;
    voices.problem = (text) => (text === '1 one' ? new CannotSay('it goes on and on') : undefined);
    await service.everyMinute();
    expect(states()).toEqual([
      ['Ready', 2],
      ['Ready', 2],
    ]);
    expect(new Set(said)).toEqual(new Set(['1 two', '2 one', '2 two']));
  });

  it('leaves out nothing when all that is read at once fails for one of them', async () => {
    const { service, voices, said, states } = world();
    voices.many = 8;
    // Both when they are begun, and the first at its turn.
    let broken = 3;
    voices.problem = () => (broken-- > 0 ? new CannotSay('out of memory') : undefined);
    await service.everyMinute();
    expect(states()).toEqual([
      ['Ready', 2],
      ['Ready', 2],
    ]);
    expect(new Set(said)).toEqual(new Set(['1 one', '1 two', '2 one', '2 two']));
  });

  it('throws the sound of a removed book away only when nothing of it is on its way any more', async () => {
    const { rows, repository, service, voices } = world();
    rows.pop();
    voices.many = 2;
    const [ends, happened]: [(() => void)[], string[]] = [[], []];
    voices.say = (_, sentence) => new Promise((done) => ends.push(() => (happened.push(sentence), done(Buffer.alloc(0)))));
    Object.assign(voices, { forget: () => Promise.resolve(happened.push('forgotten')) });
    Object.assign(repository, {
      remove: () => {
        const [gone] = rows.splice(0);
        return Promise.resolve({ ...gone, texts: [['1 one', '1 two']] });
      },
      made: () => Promise.resolve(null),
    });
    const making = service.everyMinute();
    await vi.waitFor(() => expect(ends).toHaveLength(3));
    const removing = service.remove(1, 'book1');
    const [first, second, turn] = ends;
    first();
    turn();
    await making;
    second();
    await removing;
    expect(happened).toEqual(['1 one', '1 one', '1 two', 'forgotten']);
  });

  it('says that nobody waits for it, where several are read at once', async () => {
    for (const many of [1, 8]) {
      const { service, voices } = world();
      voices.many = many;
      await service.everyMinute();
      expect(new Set(voices.asked.map(([, ahead]) => ahead))).toEqual(new Set([many > 1]));
    }
  });

  it('goes on with other voices while one is silent, and with that one when it is back', async () => {
    const { service, voices, states } = world();
    voices.silent = ['arthur'];
    await service.everyMinute();
    expect(states()).toEqual([
      ['Waiting', 0],
      ['Ready', 2],
    ]);
    voices.silent = [];
    await service.everyMinute();
    expect(states()[0]).toEqual(['Ready', 2]);
  });

  it('leaves nothing out of a book when it is the engine that fails, whatever it says', async () => {
    const { service, voices, said, states } = world();
    voices.problem = (text) => {
      if (text.startsWith('2')) return undefined;
      voices.silent = ['arthur'];
      return new CannotSay('graph execution failed');
    };
    for (let minute = 0; minute < 5; minute++) await service.everyMinute();
    expect(states()).toEqual([
      ['Waiting', 0],
      ['Ready', 2],
    ]);
    [voices.problem, voices.silent] = [null, []];
    await service.everyMinute();
    expect(said).toEqual(['2 one', '2 two', '1 one', '1 two']);
  });

  it('asks a silent voice again after each book of another', async () => {
    const { service, rows, voices, said } = world();
    rows.push({ ...structuredClone(rows[1]), id: 3, key: 'book3' });
    voices.silent = ['arthur'];
    voices.problem = (text) => {
      if (text === '2 two') voices.silent = [];
      return undefined;
    };
    await service.everyMinute();
    expect(said).toEqual(['2 one', '2 two', '1 one', '1 two', '3 one', '3 two']);
  });

  it('finds the sentences that no engine gets past in two books at once', async () => {
    const { service, voices, states } = world();
    voices.problem = (text) => (text.endsWith('one') ? new ServiceUnavailableException() : undefined);
    for (let minute = 0; minute < 3; minute++) await service.everyMinute();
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
    await service['isMade'](rows[0]);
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

  it('makes what a correction changes again, in the book that it is for', async () => {
    const { rows, corrections, service, said, states } = world();
    await service.everyMinute();
    said.length = 0;
    rows[0].book = 'one';
    rows[1].book = 'other';
    corrections.listener(1, 'two', 'other');
    await vi.waitFor(() => expect(said).toEqual(['2 second']));
    corrections.listener(1, 'two', null);
    await vi.waitFor(() => expect(said).toEqual(['2 second', '1 second', '2 second']));
    await vi.waitFor(() => expect(states()).toEqual([1, 2].map(() => ['Ready', 2])));
  });

  it('says a book as it is corrected from the moment that it has its name', async () => {
    const ask = (service: MadeService) =>
      service.ask(1, 'book1', { title: '', author: '', voice: 'arthur', atNight: false, chapters: [{ sentences: ['1 one', '1 two'] }], book: 'one' });
    // While a sentence before the corrected one is said, and while that one is.
    for (const during of ['1 one', '1 two']) {
      const { rows, service, voices, said, states } = world();
      rows[1].state = 'Stopped';
      let named: Promise<void> | undefined;
      voices.problem = (text) => void (text === during ? (named ??= ask(service)) : undefined);
      await service.everyMinute();
      await named;
      await vi.waitFor(() => expect(states()[0]).toEqual(['Ready', 2]));
      expect(said.at(-1)).toBe('1 second');
    }
  });

  it('goes on when a correction could not be worked in', async () => {
    const { repository, corrections, said } = world();
    const { of } = repository;
    repository.of = () => Promise.reject(new Error('no database'));
    corrections.listener(1, 'two', null);
    await vi.waitFor(() => expect(said).toEqual(['1 one', '1 two', '2 one', '2 two']));
    repository.of = of;
    said.length = 0;
    corrections.listener(1, 'two', null);
    await vi.waitFor(() => expect(said).toEqual(['1 two', '2 two']));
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
