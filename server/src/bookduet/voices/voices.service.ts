import { createHash } from 'node:crypto';

import { Inject, Injectable, NotFoundException, ServiceUnavailableException } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import type { ServerVoice, VoiceSettings, VoiceSettingsUpdate } from '@bookorbit/types';
import { audioToolsConfig } from '../../config/config';
import { StressesService } from '../stresses/stresses.service';
import type { Change } from '../stresses/words';
import { SPEAKERS, type Speaker } from './catalogue';
import { type Correct, correcting, readingsOf } from './correcting';
import { CannotSay, Engine, needsCard } from './engine';
import { partsOf } from './parts';
import { isCutShort, type Piece } from './piece';
import { Said } from './said';
import { packed, silence, type Sound, trimmed } from './sound';
import { pauseAfter, readTogether, textOf, type Told } from './told';
import { VoicesSettings } from './voices.settings';

/** Where the text has a line of stars, or nothing to say. */
const NOTHING_TO_SAY: Sound = { samples: silence(500, 24_000), rate: 24_000 };

/** Raise it when the same pieces are to sound otherwise: another model, another way to trim or to pack them. */
const SOUNDS_LIKE = 1;

/** What a voice reads in one go: a sentence, or some of a paragraph. */
interface Reading {
  /** As they are said. */
  sentences: string[];
  pieces: Piece[];
  /** What the sound of each sentence is kept under. */
  names: string[];
}

@Injectable()
export class VoicesService {
  /** By the name of the first sentence. */
  private readonly making = new Map<string, { sounds: Promise<(Buffer | CannotSay)[]>; ahead: boolean }>();

  constructor(
    private readonly engine: Engine,
    private readonly said: Said,
    private readonly chosen: VoicesSettings,
    private readonly stresses: StressesService,
    @Inject(audioToolsConfig.KEY) private readonly tools: ConfigType<typeof audioToolsConfig>,
  ) {}

  /** None when the server has no engine, or its owner wants none. An engine that is silent is a problem to tell the reader about. */
  async list(): Promise<{ voices: ServerVoice[]; learns: true; joins: true }> {
    if (!(await this.areOn())) return { voices: [], learns: true, joins: true };
    const models = await this.engine.models();
    const { voices } = await this.chosen.get();
    return { voices: SPEAKERS.filter((one) => voices.includes(one.id) && this.engine.has(one, models)).map(about), learns: true, joins: true };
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
  async say(id: string, told: Told, correct: Correct = asWritten, ahead = false): Promise<Buffer> {
    const speaker = await this.speaker(id);
    return this.soundOf(speaker, told, correct, isStressed(speaker) ? await this.stresses.soon(textOf(told)) : [], ahead);
  }

  /** For somebody who listens: rather with the wrong stress than not at all, when it can't be made again now. */
  async heard(id: string, told: Told, correct: Correct): Promise<Buffer> {
    try {
      return await this.say(id, told, correct);
    } catch (error) {
      if (!(error instanceof ServiceUnavailableException) || !this.isStressed(id)) throw error;
      const kept = await this.said.find(nameOf(await this.speaker(id), told, correct));
      if (!kept) throw error;
      return kept;
    }
  }

  /** Whether what is read in one go begins with this sentence. The others in it are made with it. */
  isFirst(id: string, told: Told): boolean {
    const speaker = SPEAKERS.find((one) => one.id === id);
    return typeof told === 'string' || !speaker || readTogether(told, speaker.inOneGo ?? 0).from === told.at;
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

  /** Throws the sound of [all] away. */
  async forget(id: string, all: Told[], correct: Correct = asWritten): Promise<void> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return;
    const names = new Set(await this.namesOf(speaker, all, correct));
    // What was said before its stresses were known, and before anybody told of paragraphs.
    for (const told of all) names.add(nameOf(speaker, told, correct)).add(nameOf(speaker, textOf(told), correct));
    for (const name of names) await this.said.forget(name);
  }

  /** Of each of [all], whether its sound is there. */
  async kept(id: string, all: Told[], correct: Correct = asWritten): Promise<boolean[]> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return all.map(() => false);
    const kept: boolean[] = [];
    for (const name of await this.namesOf(speaker, all, correct)) kept.push(await this.said.has(name));
    return kept;
  }

  /** Whether the voice with this [id] reads a language whose stresses aren't written. */
  isStressed(id: string): boolean {
    return SPEAKERS.some((one) => one.id === id && isStressed(one));
  }

  private async namesOf(speaker: Speaker, all: Told[], correct: Correct): Promise<string[]> {
    const stresses = isStressed(speaker) ? await this.stresses.known(all.map(textOf)) : [];
    return all.map((told, at) => nameOf(speaker, told, correct, stresses[at] ?? []));
  }

  private async find(id: string): Promise<Speaker | undefined> {
    return (await this.areOn()) ? SPEAKERS.find((one) => one.id === id) : undefined;
  }

  private async speaker(id: string): Promise<Speaker> {
    const speaker = await this.find(id);
    if (!speaker) throw new NotFoundException('This server has no such voice');
    return speaker;
  }

  private async soundOf(speaker: Speaker, told: Told, correct: Correct = asWritten, stresses: Change[] = [], ahead = false): Promise<Buffer> {
    const { reading, at } = readingOf(speaker, told, correct, stresses);
    const kept = await this.said.find(reading.names[at]);
    if (kept) return kept;
    const made = (await this.madeOnce(speaker, reading, ahead))[at];
    if (made instanceof CannotSay) throw made;
    return made;
  }

  private madeOnce(speaker: Speaker, reading: Reading, ahead: boolean): Promise<(Buffer | CannotSay)[]> {
    const [name] = reading.names;
    const before = this.making.get(name);
    if (before && (ahead || !before.ahead)) return before.sounds;
    const sounds = this.make(speaker, reading, ahead).finally(() => {
      if (this.making.get(name)?.sounds === sounds) this.making.delete(name);
    });
    this.making.set(name, { sounds, ahead });
    // What is made ahead goes last there, but may be all but done.
    return before ? Promise.any([before.sounds, sounds]).catch(() => sounds) : sounds;
  }

  /** Keeps what it makes. One sentence that can't be said is no reason to miss the others. */
  private async make(speaker: Speaker, { sentences, pieces, names }: Reading, ahead: boolean): Promise<(Buffer | CannotSay)[]> {
    const keep = async (sound: Sound, at: number): Promise<Buffer> => {
      const made = await packed(sound, this.tools.ffmpegPath, speaker.gain);
      await this.said.keep(names[at], made);
      return made;
    };
    if (sentences.length === 1) return [await keep(await this.alone(speaker, pieces, ahead), 0)];
    const together = await this.inOneGo(speaker, sentences, pieces, ahead);
    const all: (Buffer | CannotSay)[] = [];
    for (const [at, sentence] of sentences.entries()) {
      try {
        const own = speaker.pieces(sentence);
        const [last, end] = [own.at(-1), pieces.at(-1)];
        if (last && end && at === sentences.length - 1) last.pause = end.pause;
        all.push(await keep(together?.[at] ?? (await this.alone(speaker, own, ahead)), at));
      } catch (error) {
        if (!(error instanceof CannotSay)) throw error;
        all.push(error);
      }
    }
    return all;
  }

  /** The sound of each of [sentences], read in one go. Null when that can't be, or nobody can tell where one ends. */
  private async inOneGo(speaker: Speaker, sentences: string[], [piece, ...more]: Piece[], ahead: boolean): Promise<Sound[] | null> {
    if (!piece || more.length) return null;
    try {
      const parts = partsOf(trimmed(await this.engine.say(piece.text, speaker, SEED, ahead)), sentences);
      return parts && [...parts.slice(0, -1), withPause(parts[parts.length - 1], piece.pause)];
    } catch (error) {
      if (error instanceof CannotSay) return null;
      throw error;
    }
  }

  private async alone(speaker: Speaker, pieces: Piece[], ahead: boolean): Promise<Sound> {
    const parts: Buffer[] = [];
    let { rate } = NOTHING_TO_SAY;
    for (const [at, { text, pause }] of pieces.entries()) {
      const said = withPause(trimmed(await this.engine.say(text, speaker, SEED + 2 * at, ahead)), pause);
      rate = said.rate;
      parts.push(said.samples);
    }
    return parts.length ? this.engine.given({ samples: Buffer.concat(parts), rate }, speaker) : NOTHING_TO_SAY;
  }
}

const SEED = 1234;

const withPause = ({ samples, rate }: Sound, pause: number): Sound => ({ samples: Buffer.concat([samples, silence(pause, rate)]), rate });

const asWritten = correcting([]);

const isStressed = ({ language }: Speaker): boolean => language === 'ru';

const about = ({ id, name, language, about }: Speaker): ServerVoice => ({ id, name, language, about });

const nameOf = (speaker: Speaker, told: Told, correct: Correct, stresses: Change[] = []): string => {
  const { reading, at } = readingOf(speaker, told, correct, stresses);
  return reading.names[at];
};

/** What [speaker] reads in one go with the sentence [told], in which that is the one [at] this place. */
function readingOf(speaker: Speaker, told: Told, correct: Correct, stresses: Change[]): { reading: Reading; at: number } {
  const { from, texts } = readTogether(told, speaker.inOneGo ?? 0);
  // Who stresses words reads one sentence at a time.
  const sentences = texts.map((text) => correct(text, stresses));
  const last = typeof told === 'string' ? told : { ...told, text: texts[texts.length - 1], at: from + texts.length - 1 };
  const pause = pauseAfter(last, speaker.language);
  const pieces = speaker.pieces(sentences.join(' '));
  const end = pieces.at(-1);
  // The phone cuts a very long sentence at a comma.
  if (end && pause !== null && !isCutShort(texts[texts.length - 1])) end.pause = pause;
  const names = sentences.map((_, at) => digestOf(speaker, pieces, sentences.length > 1 ? [sentences, at] : []));
  return { reading: { sentences, pieces, names }, at: typeof told === 'string' ? 0 : told.at - from };
}

/** By what is said and how: when a rule changes, what it changes is made again, and nothing else. */
const digestOf = ({ request, recording, gain }: Speaker, pieces: Piece[], part: unknown[]) =>
  createHash('sha256')
    .update(JSON.stringify([SOUNDS_LIKE, request, pieces, ...(recording ? [recording, gain] : []), ...part]))
    .digest('hex');
