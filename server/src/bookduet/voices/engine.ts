import { Inject, Injectable, ServiceUnavailableException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import type { Speaker } from './catalogue';
import { samplesOf } from './sound';
import { voicesConfig } from './voices.config';

/** The first sentence after a rest waits until the model is loaded, and others may be before it. */
const SAY_MS = 120_000;
const HEALTH_MS = 3_000;

/** The engine is there and fine, and doesn't manage this text. */
export class CannotSay extends Error {}

/** audio.cpp, a program that runs next to the server and holds the models. */
@Injectable()
export class Engine {
  constructor(@Inject(voicesConfig.KEY) private readonly config: ConfigType<typeof voicesConfig>) {}

  get isSetUp(): boolean {
    return !!this.config.engineUrl;
  }

  async answers(): Promise<void> {
    await this.ask('health', { signal: AbortSignal.timeout(HEALTH_MS) });
  }

  /** The samples of [text]. The same [seed] makes the same sound. */
  async say(text: string, request: Speaker['request'], seed: number): Promise<Buffer> {
    const wav = await this.ask('v1/audio/speech', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ ...request, input: text, seed, response_format: 'wav' }),
      signal: AbortSignal.timeout(SAY_MS),
    });
    try {
      return samplesOf(wav);
    } catch (cause) {
      throw new ServiceUnavailableException('The voices of the server answer with something else than sound', { cause });
    }
  }

  private async ask(path: string, init: RequestInit): Promise<Buffer> {
    let answer: Response;
    let body: Buffer;
    try {
      answer = await fetch(`${this.config.engineUrl}/${path}`, init);
      body = Buffer.from(await answer.arrayBuffer());
    } catch (cause) {
      throw new ServiceUnavailableException('The voices of the server do not answer', { cause });
    }
    if (!answer.ok) throw new CannotSay(`The engine of the voices answered ${answer.status}: ${body.toString().slice(0, 500)}`);
    return body;
  }
}
