import { createHash } from 'node:crypto';

import { Inject, Injectable, NotFoundException, ServiceUnavailableException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import { audioToolsConfig } from '../../config/config';
import { SPEAKERS, type Speaker, type Voice } from './catalogue';
import { Engine } from './engine';
import type { Piece } from './piece';
import { Said } from './said';
import { packed, silence, trimmed } from './sound';

/** Where the text has a line of stars, or nothing to say. */
const NOTHING_TO_SAY = 500;

/** Raise it when the same pieces are to sound otherwise: another model, another way to trim or to pack them. */
const SOUNDS_LIKE = 1;

@Injectable()
export class VoicesService {
  private readonly making = new Map<string, Promise<Buffer>>();

  constructor(
    private readonly engine: Engine,
    private readonly said: Said,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
  ) {}

  /** None when the server has no engine. One that is silent is a problem to tell the reader about. */
  async list(): Promise<{ voices: Voice[] }> {
    if (!this.engine.isSetUp) return { voices: [] };
    await this.answers();
    return { voices: SPEAKERS.map(({ id, name, language, about }) => ({ id, name, language, about })) };
  }

  /** Throws when nothing can be said now. */
  async answers(): Promise<void> {
    if (!this.engine.isSetUp) throw new ServiceUnavailableException('This server has no engine for voices');
    await this.engine.answers();
  }

  sample(id: string): Promise<Buffer> {
    const speaker = this.speaker(id);
    return this.soundOf(speaker, speaker.sample);
  }

  say(id: string, text: string): Promise<Buffer> {
    return this.soundOf(this.speaker(id), text);
  }

  has(id: string): boolean {
    return !!this.find(id);
  }

  /** Throws the sound of [texts] away. */
  async forget(id: string, texts: string[]): Promise<void> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (speaker) for (const text of texts) await this.said.forget(nameOf(speaker, speaker.pieces(text)));
  }

  private find(id: string): Speaker | undefined {
    return this.engine.isSetUp ? SPEAKERS.find((one) => one.id === id) : undefined;
  }

  private speaker(id: string): Speaker {
    const speaker = this.find(id);
    if (!speaker) throw new NotFoundException('This server has no such voice');
    return speaker;
  }

  private async soundOf(speaker: Speaker, text: string): Promise<Buffer> {
    const pieces = speaker.pieces(text);
    const name = nameOf(speaker, pieces);
    const kept = await this.said.find(name);
    if (kept) return kept;
    const making = this.making.get(name) ?? this.make(speaker, pieces, name).finally(() => this.making.delete(name));
    this.making.set(name, making);
    return making;
  }

  private async make(speaker: Speaker, pieces: Piece[], name: string): Promise<Buffer> {
    const parts: Buffer[] = [];
    for (const [at, { text, pause }] of pieces.entries())
      parts.push(trimmed(await this.engine.say(text, speaker.request, 1234 + 2 * at)), silence(pause));
    const sound = await packed(parts.length ? Buffer.concat(parts) : silence(NOTHING_TO_SAY), this.tools.ffmpegPath);
    await this.said.keep(name, sound);
    return sound;
  }
}

/** By what is said and how: when a rule changes, what it changes is made again, and nothing else. */
const nameOf = ({ request }: Speaker, pieces: Piece[]) =>
  createHash('sha256')
    .update(JSON.stringify([SOUNDS_LIKE, request, pieces]))
    .digest('hex');
