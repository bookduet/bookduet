import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join, relative } from 'node:path';

import { overlap, QUIET, settledFolders } from './folders';
import { people } from './drop.repository';

describe('settledFolders', () => {
  let root: string;
  const later = () => Date.now() + QUIET + 1_000;

  const put = async (...paths: string[]) => {
    for (const path of paths) {
      await mkdir(dirname(join(root, path)), { recursive: true });
      await writeFile(join(root, path), 'x');
    }
  };
  const seen = async (now = later()) =>
    Object.fromEntries(
      (await settledFolders(root, now)).map(({ path, texts, audio, beside, wrapped }) => [
        relative(root, path),
        [texts, audio, beside, wrapped].map((files) => files.map((file) => relative(path, file.path)).sort()),
      ]),
    );

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'bookduet-folders-'));
  });
  afterEach(() => rm(root, { recursive: true, force: true }));

  it('tells texts, audio, covers and MP4 films apart, folder by folder', async () => {
    await put('loose.epub', 'A/a.fb2', 'A/a.m4b', 'A/cover.jpg', 'A/B/01.mp3', 'C/film.mp4', 'D/cover.jpg');
    expect(await seen()).toEqual({
      '': [['loose.epub'], [], [], []],
      A: [['a.fb2'], ['a.m4b'], ['cover.jpg'], []],
      'A/B': [[], ['01.mp3'], [], []],
      C: [[], [], [], ['film.mp4']],
    });
  });

  it('has the discs of a book in one folder', async () => {
    await put('Book/CD 1/01.mp3', 'Book/CD 2/01.mp3');
    expect(await seen()).toEqual({ Book: [[], ['CD 1/01.mp3', 'CD 2/01.mp3'], [], []] });
  });

  it('waits for all of a folder, and for a copy that has another name until it is done', async () => {
    await put('Book/01.mp3');
    expect(await seen(Date.now())).toEqual({});
    const now = later();
    expect(Object.keys(await seen(now))).toEqual(['Book']);
    await put('Book/.02.mp3.partial');
    expect(await seen(Date.now() + QUIET - 5_000)).toEqual({});
    expect(await seen()).toEqual({ Book: [[], ['01.mp3'], [], []] });
  });
});

it.each([
  ['/data/drop', '/data/drop', true],
  ['/data/drop', '/data', true],
  ['/data', '/data/drop/', true],
  ['/data/drop', '/', true],
  ['/data/drop', '/data/dropped', false],
  ['/data/drop', '/books', false],
])('%s and %s overlap: %s', (one, other, expected) => expect(overlap(one, other)).toBe(expected));

it.each([
  ['Neil Gaiman, Terry Pratchett', ['Neil Gaiman', 'Terry Pratchett']],
  ['Taylor, Dennis', ['Taylor, Dennis']],
  ['Аркадий Стругацкий; Борис Стругацкий', ['Аркадий Стругацкий', 'Борис Стругацкий']],
  ['', []],
])('%s names %j', (authors, expected) => expect(people(authors)).toEqual(expected));
