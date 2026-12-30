import { mkdir, mkdtemp, readdir, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { HistoryController } from './history.controller';

it('leaves no file of a reader behind when the server was stopped while reading it', async () => {
  const appDataPath = await mkdtemp(join(tmpdir(), 'history-'));
  const controller = new HistoryController({} as never, { appDataPath } as never);
  await expect(controller.onModuleInit()).resolves.toBeUndefined();

  await mkdir(join(appDataPath, 'bookduet-history', 'one-a'), { recursive: true });
  await writeFile(join(appDataPath, 'bookduet-history', 'one-a', 'file'), 'all that somebody read');
  await writeFile(join(appDataPath, 'other'), 'not ours');
  await controller.onModuleInit();
  expect(await readdir(appDataPath)).toEqual(['other']);
});
