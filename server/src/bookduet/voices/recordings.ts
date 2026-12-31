import { existsSync } from 'node:fs';
import { join } from 'node:path';

import { Inject, Injectable } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import { audioToolsConfig } from '../../config/config';
import { throughFfmpeg, wavOf } from './sound';

const RATE = 48_000;
/** Beside this file, or where the build puts what is not code. */
const FOLDERS = [join(__dirname, 'recordings'), join(__dirname, '../../src/bookduet/voices/recordings')];

/** How each voice of a model that imitates sounds. VoxCPM2 made them from a description: they are nobody's voice. */
@Injectable()
export class Recordings {
  private readonly read = new Map<string, Promise<string>>();

  constructor(@Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>) {}

  /** The WAV file of one, in Base64 as the engine takes it. */
  of(name: string): Promise<string> {
    const wav = this.read.get(name) ?? this.open(name);
    this.read.set(name, wav);
    wav.catch(() => this.read.delete(name));
    return wav;
  }

  private async open(name: string): Promise<string> {
    const file = FOLDERS.map((folder) => join(folder, `${name}.flac`)).find((path) => existsSync(path));
    if (!file) throw new Error(`The recording of ${name} is missing from this build`);
    const args = ['-i', file, '-f', 's16le', '-ar', String(RATE), '-ac', '1', 'pipe:1'];
    return wavOf({ samples: await throughFfmpeg(this.tools.ffmpegPath, args, Buffer.alloc(0)), rate: RATE }).toString('base64');
  }
}
