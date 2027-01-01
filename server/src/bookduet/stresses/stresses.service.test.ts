import { createHash } from 'node:crypto';

import { Silent } from './judge';
import { StressesService } from './stresses.service';
import type { Change, Doubt } from './words';

const A = '\u0301';
const CASTLE = `за${A}мок`;
const LOCK = `замо${A}к`;
const HANDS = `ру${A}ки`;
/** Grammar settles the hands, and only somebody who knows the meaning the castle. */
const TEXT = 'Белый замок и в руки.';

type Told = { at: number; said: string | null; byReader?: true }[];

/** The table with what is [told] of that sentence, and a judge who thinks as long as he likes. */
function world(told?: Told, means: () => Promise<string | null> = () => Promise.resolve(CASTLE)) {
  const rows = told ? [{ sentence: createHash('sha256').update(TEXT).digest('hex'), told }] : [];
  const found = () => Object.assign(Promise.resolve(rows), { for: () => Promise.resolve(rows) });
  const db = {
    select: () => ({ from: () => ({ where: found }) }),
    insert: () => ({ values: (row: (typeof rows)[0]) => ({ onConflictDoNothing: () => Promise.resolve(rows.length || rows.push(row)) }) }),
    update: () => ({ set: (row: { told: Told }) => ({ where: () => Promise.resolve(Object.assign(rows[0], row)) }) }),
    transaction: (work: (db: unknown) => Promise<void>) => work(db),
  };
  const settle = vi.fn<(text: string, doubt: Doubt) => Promise<string | null>>(means);
  const judge = { isSetUp: true, settle };
  return { service: new StressesService(db as never, judge as never), rows, judge };
}

const saidIn = (changes: Change[] | null) => changes?.map(({ said }) => said);

describe('StressesService', () => {
  it('asks once about what grammar leaves open, and keeps only that', async () => {
    const { service, rows, judge } = world();
    expect(await service.known([TEXT])).toEqual([null]);
    expect(saidIn((await service.sofar([TEXT]))[0])).toEqual([HANDS]);
    expect((await Promise.all([service.ask(TEXT), service.soon(TEXT)])).map(saidIn)).toEqual([
      [CASTLE, HANDS],
      [CASTLE, HANDS],
    ]);
    expect(judge.settle.mock.calls.map(([, { word }]) => word)).toEqual(['замок']);
    expect(rows[0].told).toEqual([{ at: 6, said: CASTLE }]);
    expect(saidIn((await service.known([TEXT]))[0])).toEqual([CASTLE, HANDS]);
    expect(saidIn(service.byGrammar([TEXT])[0])).toEqual([HANDS]);
  });

  it('remembers that nobody is sure, and lets the reader say', async () => {
    const { service, judge } = world(undefined, () => Promise.resolve(null));
    expect(saidIn(await service.ask(TEXT))).toEqual([HANDS]);
    await service.ask(TEXT);
    expect(judge.settle).toHaveBeenCalledTimes(1);
    expect(await service.unsure([TEXT])).toMatchObject({ settled: 1, words: [[{ at: 6, word: 'замок' }]] });

    expect(await service.settle(TEXT, 6, 'замокк')).toBe(false);
    expect(await service.settle(TEXT, 6, LOCK)).toBe(true);
    expect(saidIn((await service.known([TEXT]))[0])).toEqual([LOCK, HANDS]);
    expect(await service.unsure([TEXT])).toMatchObject({ settled: 1, words: [[{ at: 6, said: LOCK }]] });
  });

  it('takes the word of a reader rather than that of grammar or of the judge', async () => {
    const byReader = { at: 16, said: `руки${A}`, byReader: true as const };
    const { service, rows } = world([byReader], () => {
      // While the judge thinks, the reader settles the other word too.
      rows[0].told = [byReader, { at: 6, said: LOCK, byReader: true }];
      return Promise.resolve(CASTLE);
    });
    expect(saidIn(await service.ask(TEXT))).toEqual([LOCK, `руки${A}`]);
    expect(rows[0].told).toHaveLength(2);
  });

  it('knows what grammar settles while the judge is silent, and asks again later', async () => {
    const { service, rows, judge } = world(undefined, () => Promise.reject(new Silent()));
    expect(await service.ask(TEXT)).toBeNull();
    expect(saidIn(await service.soon(TEXT))).toEqual([HANDS]);
    expect(await service.settle(TEXT, 6, LOCK)).toBe(false);
    expect(rows).toEqual([]);
    judge.settle.mockRejectedValue(new TypeError());
    await expect(service.ask(TEXT)).rejects.toThrow(TypeError);
    judge.isSetUp = false;
    expect([service.canAsk, await service.ask(TEXT)]).toEqual([false, null]);
    expect(judge.settle).toHaveBeenCalledTimes(3);
  });
});
