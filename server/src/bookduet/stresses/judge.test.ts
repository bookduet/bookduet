import { fakeJudge } from '../../../test/bookduet/fake-judge';
import { Judge, Silent } from './judge';
import { stressesConfig } from './stresses.config';
import { doubtsIn } from './words';

const A = '\u0301';

describe('The judge', () => {
  let model: Awaited<ReturnType<typeof fakeJudge>>;
  let judge: Judge;

  beforeEach(async () => {
    model = await fakeJudge();
    judge = new Judge({ judgeUrl: model.url, judgeModel: 'qwen', judgePriority: 'background' });
  });
  afterEach(() => {
    vi.useRealTimers();
    return model.close();
  });

  const settle = (sentence: string) => Promise.all(doubtsIn(sentence).map((doubt) => judge.settle(sentence, doubt)));
  /** Picks the meaning that begins with [start]. */
  const picks = (start: string) => (_: string, __: string, meanings: string[]) => meanings.findIndex((one) => one.startsWith(start));

  it('chooses by the meaning, whichever stands first', async () => {
    model.how.means = picks('дворец');
    expect(await settle('Старый замок.')).toEqual([`за${A}мок`]);
    model.how.means = picks('запор');
    expect(await settle('Старый замок.')).toEqual([`замо${A}к`]);
    expect(model.asked).toHaveLength(4);
    expect(model.bodies[0]).toMatchObject({ model: 'qwen', priority: 'background' });
  });

  it('thinks longer where it is not sure, and says so when that does not help', async () => {
    model.how.means = (sentence, word, meanings, isLong) => (isLong ? picks('дворец')(sentence, word, meanings) : null);
    expect(await settle('Старый замок.')).toEqual([`за${A}мок`]);
    expect(model.asked.map(({ isLong }) => isLong)).toEqual([false, false, true, true]);
    model.how.means = () => null;
    expect(await settle('Старый замок.')).toEqual([null]);
  });

  it('is not asked what grammar settles', async () => {
    expect(await settle('Две руки.')).toEqual([`руки${A}`]);
    expect(model.asked).toEqual([]);
  });

  it('is shown which one is meant when a word is there twice', async () => {
    await settle('Все знают всё, все.');
    expect(new Set(model.asked.map(({ sentence, word }) => `${sentence} ${word}`))).toEqual(
      new Set(['[Все] знают всё, все. [все]', 'Все знают всё, [все]. [все]']),
    );
  });

  it('answers one question at a time', async () => {
    model.how.waits = () => new Promise((done) => setTimeout(done, 5));
    await Promise.all([settle('Старый замок.'), settle('Новый замок.')]);
    expect(model.asked).toHaveLength(4);
    expect(model.how.atOnce).toBe(1);
  });

  it('is left alone for a minute when it does not answer', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    model.how.status = 500;
    await expect(settle('Старый замок.')).rejects.toThrow(Silent);
    model.how.status = 200;
    await expect(settle('Старый замок.')).rejects.toThrow(Silent);
    expect(model.asked).toHaveLength(1);
    vi.setSystemTime(Date.now() + 61_000);
    expect(await settle('Старый замок.')).toHaveLength(1);
  });

  it('has not answered when it says nothing', async () => {
    model.how.isMute = true;
    await expect(settle('Старый замок.')).rejects.toThrow(Silent);
  });
});

describe('Where the judge is', () => {
  afterEach(() => vi.unstubAllEnvs());

  it.each([
    ['', undefined],
    ['http://mac:1/', 'http://mac:1'],
    [' http://mac:1/v1 ', 'http://mac:1'],
    ['http://mac:1/v1/', 'http://mac:1'],
  ])('is an address: "%s"', (written, judgeUrl) => {
    vi.stubEnv('STRESS_JUDGE_URL', written);
    vi.stubEnv('STRESS_JUDGE_PRIORITY', '');
    vi.stubEnv('STRESS_JUDGE_MODEL', '');
    expect(stressesConfig()).toEqual({ judgeUrl, judgeModel: 'default', judgePriority: undefined });
  });
});
