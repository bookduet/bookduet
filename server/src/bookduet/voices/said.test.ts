import { mkdtemp, readdir, rm, stat, utimes } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { Said } from './said';

const DAY = 24 * 60 * 60 * 1000;

describe('Said', () => {
  let folder: string;
  let said: Said;

  beforeEach(async () => {
    folder = await mkdtemp(join(tmpdir(), 'said-'));
    said = new Said({ appDataPath: folder } as never);
  });
  afterEach(() => rm(folder, { recursive: true, force: true }));

  const pathOf = (name: string) => join(folder, 'bookduet', 'voices', name.slice(0, 2), `${name}.ogg`);
  const keep = async (name: string, bytes: number, daysAgo = 0) => {
    await said.keep(name, Buffer.alloc(bytes));
    const then = new Date(Date.now() - daysAgo * DAY);
    await utimes(pathOf(name), then, then);
  };
  const names = async () =>
    (await readdir(folder, { recursive: true }))
      .filter((one) => one.endsWith('.ogg'))
      .map((one) => one.slice(-8, -4))
      .sort();

  it('knows how much there is, also of what a run before this one made', async () => {
    expect(await said.usedBytes()).toBe(0);
    await keep('aa01', 100);
    expect(await said.usedBytes()).toBe(100);
    expect(await new Said({ appDataPath: folder } as never).usedBytes()).toBe(100);
    await said.forget('aa01');
    expect(await said.usedBytes()).toBe(0);
  });

  it('leaves everything while there is room', async () => {
    await keep('aa01', 100, 300);
    await said.makeRoom(100);
    expect(await names()).toEqual(['aa01']);
  });

  it('throws away what nobody heard for longest, and no more than it must', async () => {
    // The oldest is the last that it comes to.
    await keep('dd01', 100, 30);
    await keep('bb02', 100, 20);
    await keep('bb03', 100, 20);
    await keep('aa04', 100, 1);
    await said.makeRoom(250);
    const left = await names();
    expect(left).toHaveLength(2);
    expect(left).toContain('aa04');
    expect(await said.usedBytes()).toBe(200);
  });

  it('keeps what somebody heard again', async () => {
    await keep('aa01', 100, 30);
    await keep('bb02', 100, 20);
    expect(await said.find('aa01')).toHaveLength(100);
    expect((await stat(pathOf('aa01'))).mtimeMs).toBeGreaterThan(Date.now() - DAY);
    await said.makeRoom(100);
    expect(await names()).toEqual(['aa01']);
  });

  it('says whether it has a sentence, and that is not hearing it', async () => {
    await keep('aa01', 100, 30);
    expect(await said.has('aa01')).toBe(true);
    expect(await said.has('aa02')).toBe(false);
    expect((await stat(pathOf('aa01'))).mtimeMs).toBeLessThan(Date.now() - DAY);
  });
});
