import { Inject, Injectable, ServiceUnavailableException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import type { Speaker } from './catalogue';
import { Recordings } from './recordings';
import { partOf, secondsOf, silence, type Sound, soundIn, trimmed, wavOf } from './sound';
import { voicesConfig } from './voices.config';

/** The first sentence after a rest waits until the model is loaded, and others may be before it. */
const SAY_MS = 120_000;
const HEALTH_MS = 3_000;

/** It reads as whoever is in a recording. Without a graphics card it takes longer to say something than to hear it. */
const IMITATES = 'voxcpm2';
/** It gives what one voice has read to another speaker, with every stress and pause where it was. */
const TURNS = 'miocodec';
/** It blurs the words near an end, and what is short. So this is said before and after, and cut off again. */
const AROUND = 'Дверь была открыта, и в передней горел свет';
const PAUSE_MS = 300;

/** The engine is there and fine, and doesn't manage this text. */
export class CannotSay extends Error {}

/** The engine is there, and busy or without the memory for the model. The text is not to blame. */
export class NotNow extends ServiceUnavailableException {}

/** The models by the address of their engine: null when it is silent, for nobody knows them then. */
export type Models = Record<string, Set<string> | null>;

/** audio.cpp, a program that runs next to the server and holds the models. A second one may run on a graphics card. */
@Injectable()
export class Engine {
  private readonly around = new Map<string, Promise<Sound>>();

  constructor(
    @Inject(voicesConfig.KEY) private readonly config: ConfigType<typeof voicesConfig>,
    private readonly recordings: Recordings,
  ) {}

  get isSetUp(): boolean {
    return !!this.config.engineUrl;
  }

  get hasCard(): boolean {
    return !!this.config.cardUrl;
  }

  /** Throws when [speaker] can't be heard now. */
  async answers(speaker: Speaker): Promise<void> {
    for (const model of modelsOf(speaker))
      await this.firstOf(model, async (place) => {
        if (!(await this.modelsAt(place)).has(model)) throw nowhere();
      });
  }

  /** What there is. Throws when the engine beside the server is silent. */
  async models(): Promise<Models> {
    const { engineUrl, cardUrl } = this.config;
    return {
      ...(cardUrl ? { [cardUrl]: await this.modelsAt(cardUrl).catch(() => null) } : {}),
      ...(engineUrl ? { [engineUrl]: await this.modelsAt(engineUrl) } : {}),
    };
  }

  /** Whether [speaker] can read here. The voices of a silent engine are not gone. */
  has(speaker: Speaker, models: Models | null): boolean {
    return modelsOf(speaker).every((model) => this.placesOf(model).some((place) => models?.[place]?.has(model) ?? true));
  }

  /** The same [seed] makes the same sound. */
  async say(text: string, speaker: Speaker, seed: number): Promise<Sound> {
    const { request, recording } = speaker;
    const imitated = recording && needsCard(speaker) ? { voice_ref: await this.like(recording) } : {};
    return this.speech(text, { ...request, ...imitated }, seed);
  }

  /** What [say] has [read], a whole sentence, as [speaker] says it. */
  async given(read: Sound, speaker: Speaker): Promise<Sound> {
    const { recording } = speaker;
    if (!recording || needsCard(speaker)) return read;
    const { rate } = read;
    const [around, pause] = [await this.spokenAround(speaker), silence(PAUSE_MS, rate)];
    const all = Buffer.concat([around.samples, pause, read.samples, pause, around.samples]);
    const request = { audio_base64: wavOf({ samples: all, rate }).toString('base64'), voice_ref: await this.like(recording) };
    const answer = await this.firstOf(TURNS, (place) => this.ask(place, 'v1/tasks/run', posted({ model: TURNS, request })));
    const whole = asSound(answer, (body) => Buffer.from((JSON.parse(body.toString()) as { audio: string }).audio, 'base64'));
    return partOf(whole, secondsOf(around) + PAUSE_MS / 1000, secondsOf(read));
  }

  private async speech(input: string, request: Speaker['request'] & { voice_ref?: object }, seed: number): Promise<Sound> {
    const body = { ...request, input, seed, response_format: 'wav' };
    return asSound(await this.firstOf(request.model, (place) => this.ask(place, 'v1/audio/speech', posted(body))));
  }

  private spokenAround({ request }: Speaker): Promise<Sound> {
    const key = JSON.stringify(request);
    const sound = this.around.get(key) ?? this.speech(AROUND, request, 1234).then(trimmed);
    this.around.set(key, sound);
    sound.catch(() => this.around.delete(key));
    return sound;
  }

  private async like(recording: string): Promise<object> {
    return { type: 'base64', data: await this.recordings.of(recording) };
  }

  /** [TURNS] runs without a graphics card too, twenty times slower. */
  private placesOf(model: string): string[] {
    const { engineUrl, cardUrl } = this.config;
    const places = model === IMITATES ? [cardUrl] : model === TURNS ? [cardUrl, engineUrl] : [engineUrl];
    return places.filter((place) => place !== undefined);
  }

  /** What the first place that is there for [model] says to [question]. */
  private async firstOf<T>(model: string, question: (place: string) => Promise<T>): Promise<T> {
    let problem = nowhere();
    for (const place of this.placesOf(model)) {
      try {
        return await question(place);
      } catch (error) {
        if (!(error instanceof ServiceUnavailableException)) throw error;
        problem = error;
      }
    }
    throw problem;
  }

  private async modelsAt(place: string): Promise<Set<string>> {
    const answer = await this.ask(place, 'v1/models', { signal: AbortSignal.timeout(HEALTH_MS) });
    const { data } = JSON.parse(answer.toString()) as { data: { id: string }[] };
    return new Set(data.map(({ id }) => id));
  }

  private async ask(url: string, path: string, init: RequestInit): Promise<Buffer> {
    let answer: Response;
    let body: Buffer;
    try {
      answer = await fetch(`${url}/${path}`, init);
      body = Buffer.from(await answer.arrayBuffer());
    } catch (cause) {
      throw new ServiceUnavailableException('The voices of the server do not answer', { cause });
    }
    if (answer.ok) return body;
    const problem = `The engine of the voices answered ${answer.status}: ${body.toString().slice(0, 500)}`;
    if (answer.status === 503 || /memory|allocat/i.test(problem)) throw new NotNow(problem);
    throw new CannotSay(problem);
  }
}

export const needsCard = ({ request }: Speaker): boolean => request.model === IMITATES;

const modelsOf = (speaker: Speaker): string[] => [speaker.request.model, ...(speaker.recording && !needsCard(speaker) ? [TURNS] : [])];

const nowhere = () => new ServiceUnavailableException('What this voice needs runs nowhere beside the server');

const posted = (body: object): RequestInit => ({
  method: 'POST',
  headers: { 'content-type': 'application/json' },
  body: JSON.stringify(body),
  signal: AbortSignal.timeout(SAY_MS),
});

function asSound(answer: Buffer, wavIn: (body: Buffer) => Buffer = (body) => body): Sound {
  try {
    return soundIn(wavIn(answer));
  } catch (cause) {
    throw new ServiceUnavailableException('The voices of the server answer with something else than sound', { cause });
  }
}
