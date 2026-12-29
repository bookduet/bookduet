import { plainToInstance } from 'class-transformer';
import { validateSync } from 'class-validator';

import { dropConfig } from './drop.config';
import { DropAnswerDto, DropLibraryDto } from './drop.dto';

describe('Where the drop folder is', () => {
  afterEach(() => vi.unstubAllEnvs());

  it.each([
    ['the one that is named', { BOOKDUET_DROP_PATH: ' /drop/ ', APP_DATA_PATH: '/data' }, '/drop'],
    ['beside the data, when none is', { BOOKDUET_DROP_PATH: ' ', APP_DATA_PATH: '/srv/bookduet' }, '/srv/bookduet/drop'],
    ['in the usual place, when nothing is said', { BOOKDUET_DROP_PATH: undefined, APP_DATA_PATH: undefined }, '/data/drop'],
  ])('%s', (_, env, path) => {
    for (const [name, value] of Object.entries(env)) vi.stubEnv(name, value);
    expect(dropConfig()).toEqual({ path });
  });
});

describe('What the page of the drop folder may send', () => {
  const isFine = (kind: new () => object, sent: object) => validateSync(plainToInstance(kind, sent)).length === 0;

  it('takes the number of a library, and yes or no', () => {
    expect([{ libraryId: 4 }, { libraryId: 0 }, { libraryId: 1.5 }, { libraryId: '4' }, {}].map((sent) => isFine(DropLibraryDto, sent))).toEqual([
      true,
      false,
      false,
      false,
      false,
    ]);
    expect([{ same: true }, { same: false }, { same: 'no' }, {}].map((sent) => isFine(DropAnswerDto, sent))).toEqual([true, true, false, false]);
  });
});
