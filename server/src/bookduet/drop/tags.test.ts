import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { tagsOf } from './tags';

describe('What an audio file says about itself', () => {
  let folder: string;
  const file = async (name: string) => {
    await writeFile(join(folder, name), 'sound');
    return join(folder, name);
  };
  /** Like ffprobe, which takes some MP3s for WAVs with a wrong start unless it is told what they are. */
  const probe = async (answers: string) => {
    const path = join(folder, 'ffprobe');
    await writeFile(
      path,
      `#!/bin/sh\ncase " $* " in ${answers}) echo '{"format":{"duration":"60"},"streams":[{"codec_type":"audio"}]}' ;; *) exit 1 ;; esac\n`,
      {
        mode: 0o755,
      },
    );
    return path;
  };

  beforeEach(async () => {
    folder = await mkdtemp(join(tmpdir(), 'tags-'));
  });
  afterEach(() => rm(folder, { recursive: true }));

  it('reads an MP3 that looks like something else', async () => {
    expect(await tagsOf(await file('4 of 5.MP3'), await probe('*" -f mp3 "*'))).toMatchObject({ seconds: 60 });
  });

  it('takes nothing else for an MP3', async () => {
    expect(await tagsOf(await file('a.m4b'), await probe('*" -f mp3 "*'))).toBe('broken');
  });

  it('says when an MP3 is broken', async () => {
    expect(await tagsOf(await file('a.mp3'), await probe('never'))).toBe('broken');
  });
});
