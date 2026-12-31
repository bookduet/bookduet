import { createHash } from 'node:crypto';

import { Inject, Injectable, NotFoundException, ServiceUnavailableException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import type { ServerVoice, VoiceSettings, VoiceSettingsUpdate } from '@bookorbit/types';
import { audioToolsConfig } from '../../config/config';
import { StressesService } from '../stresses/stresses.service';
import { SPEAKERS, type Speaker } from './catalogue';
import { type Correct, correcting, readingsOf } from './correcting';
import { Engine, needsCard } from './engine';
import type { Piece } from './piece';
import { Said } from './said';
import { packed, silence, type Sound, trimmed } from './sound';
import { VoicesSettings } from './voices.settings';

/** Where the text has a line of stars, or nothing to say. */
const NOTHING_TO_SAY: Sound = { samples: silence(500, 24_000), rate: 24_000 };

/** Raise it when the same pieces are to sound otherwise: another model, another way to trim or to pack them. */
const SOUNDS_LIKE = 1;

@Injectable()
export class VoicesService {
  private readonly making = new Map<string, { sound: Promise<Buffer>; ahead: boolean }>();

  constructor(
    private readonly engine: Engine,
    private readonly said: Said,
    private readonly chosen: VoicesSettings,
    private readonly stresses: StressesService,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
  ) {}

  /** None when the server has no engine, or its owner wants none. An engine that is silent is a problem to tell the reader about. */
  async list(): Promise<{ voices: ServerVoice[]; learns: true }> {
    if (!(await this.areOn())) return { voices: [], learns: true };
    const models = await this.engine.models();
    const { voices } = await this.chosen.get();
    return { voices: SPEAKERS.filter((one) => voices.includes(one.id) && this.engine.has(one, models)).map(about), learns: true };
  }

  async settings(): Promise<VoiceSettings> {
    const { voices, ...chosen } = await this.chosen.get();
    const models = this.engine.isSetUp ? await this.engine.models().catch(() => null) : null;
    const all = SPEAKERS.map((one) => ({
      ...{ ...about(one), isUsual: one.isUsual, isOffered: voices.includes(one.id) },
      ...(this.engine.has(one, models) ? {} : { missing: needsCard(one) && !this.engine.hasCard ? ('card' as const) : ('model' as const) }),
    }));
    return { ...chosen, isSetUp: this.engine.isSetUp, usedBytes: await this.said.usedBytes(), voices: all };
  }

  async choose(what: VoiceSettingsUpdate): Promise<VoiceSettings> {
    await this.chosen.set(what);
    return this.settings();
  }

  async areOn(): Promise<boolean> {
    return this.engine.isSetUp && (await this.chosen.get()).isOn;
  }

  /** Throws when the voice with this [id] can say nothing now. */
  async answers(id: string): Promise<void> {
    if (!this.engine.isSetUp) throw new ServiceUnavailableException('This server has no engine for voices');
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (speaker) await this.engine.answers(speaker);
  }

  async sample(id: string): Promise<Buffer> {
    const speaker = await this.speaker(id);
    return this.soundOf(speaker, speaker.sample);
  }

  /** How many sentences the voice with this [id] reads in not much more time than one. */
  async together(id: string): Promise<number> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    return speaker ? this.engine.together(speaker) : 1;
  }

  /** Also with a voice that is no longer offered: somebody is in the middle of a book with it. What is made [ahead], for nobody who waits, goes last where several are read at once. */
  async say(id: string, text: string, correct: Correct = asWritten, ahead = false): Promise<Buffer> {
    const speaker = await this.speaker(id);
    return this.soundOf(speaker, correct(text, isStressed(speaker) ? await this.stresses.soon(text) : []), ahead);
  }

  /** For somebody who listens: rather with the wrong stress than not at all, when it can't be made again now. */
  async heard(id: string, text: string, correct: Correct): Promise<Buffer> {
    try {
      return await this.say(id, text, correct);
    } catch (error) {
      if (!(error instanceof ServiceUnavailableException) || !this.isStressed(id)) throw error;
      const speaker = await this.speaker(id);
      const kept = await this.said.find(nameOf(speaker, speaker.pieces(correct(text))));
      if (!kept) throw error;
      return kept;
    }
  }

  /** How a word can be said, for the reader to choose from. */
  async readings(id: string, word: string): Promise<string[]> {
    return readingsOf(word, (await this.speaker(id)).language);
  }

  /** Whether there is such a voice, on or off. */
  knows(id: string): boolean {
    return SPEAKERS.some((one) => one.id === id);
  }

  async has(id: string): Promise<boolean> {
    return !!(await this.find(id));
  }

  /** Throws the sound of [texts] away. */
  async forget(id: string, texts: string[], correct: Correct = asWritten): Promise<void> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return;
    const names = new Set(await this.namesOf(speaker, texts, correct));
    // What was said before its stresses were known.
    for (const text of texts) names.add(nameOf(speaker, speaker.pieces(correct(text))));
    for (const name of names) await this.said.forget(name);
  }

  /** Of each of [texts], whether its sound is there. */
  async kept(id: string, texts: string[], correct: Correct = asWritten): Promise<boolean[]> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return texts.map(() => false);
    const kept: boolean[] = [];
    for (const name of await this.namesOf(speaker, texts, correct)) kept.push(await this.said.has(name));
    return kept;
  }

  /** Whether the voice with this [id] reads a language whose stresses aren't written. */
  isStressed(id: string): boolean {
    return SPEAKERS.some((one) => one.id === id && isStressed(one));
  }

  private async namesOf(speaker: Speaker, texts: string[], correct: Correct): Promise<string[]> {
    const stresses = isStressed(speaker) ? await this.stresses.known(texts) : [];
    return texts.map((text, at) => nameOf(speaker, speaker.pieces(correct(text, stresses[at] ?? []))));
  }

  private async find(id: string): Promise<Speaker | undefined> {
    return (await this.areOn()) ? SPEAKERS.find((one) => one.id === id) : undefined;
  }

  private async speaker(id: string): Promise<Speaker> {
    const speaker = await this.find(id);
    if (!speaker) throw new NotFoundException('This server has no such voice');
    return speaker;
  }

  private async soundOf(speaker: Speaker, text: string, ahead = false): Promise<Buffer> {
    const pieces = speaker.pieces(text);
    const name = nameOf(speaker, pieces);
    const kept = await this.said.find(name);
    if (kept) return kept;
    const before = this.making.get(name);
    if (before && (ahead || !before.ahead)) return before.sound;
    const sound = this.make(speaker, pieces, name, ahead).finally(() => {
      if (this.making.get(name)?.sound === sound) this.making.delete(name);
    });
    this.making.set(name, { sound, ahead });
    // What is made ahead goes last there, but may be all but done.
    return before ? Promise.any([before.sound, sound]).catch(() => sound) : sound;
  }

  private async make(speaker: Speaker, pieces: Piece[], name: string, ahead: boolean): Promise<Buffer> {
    const parts: Buffer[] = [];
    let { rate } = NOTHING_TO_SAY;
    for (const [at, { text, pause }] of pieces.entries()) {
      const said = trimmed(await this.engine.say(text, speaker, 1234 + 2 * at, ahead));
      rate = said.rate;
      parts.push(said.samples, silence(pause, rate));
    }
    const all = parts.length ? await this.engine.given({ samples: Buffer.concat(parts), rate }, speaker) : NOTHING_TO_SAY;
    const sound = await packed(all, this.tools.ffmpegPath, speaker.gain);
    await this.said.keep(name, sound);
    return sound;
  }
}

const asWritten = correcting([]);

const isStressed = ({ language }: Speaker): boolean => language === 'ru';

const about = ({ id, name, language, about }: Speaker): ServerVoice => ({ id, name, language, about });

/** By what is said and how: when a rule changes, what it changes is made again, and nothing else. */
const nameOf = ({ request, recording, gain }: Speaker, pieces: Piece[]) =>
  createHash('sha256')
    .update(JSON.stringify([SOUNDS_LIKE, request, pieces, ...(recording ? [recording, gain] : [])]))
    .digest('hex');
