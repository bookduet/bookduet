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

/** So often an engine may be gone after what it was to read in one go, before it gets the sentences one by one. */
const MOST_FAILURES = 2;
/** More of them than that are forgotten. */
const MOST_FAILING = 1000;

/** What a voice reads in one go: a sentence, or some of a paragraph. */
interface Reading {
  /** The pieces of each sentence. */
  parts: Piece[][];
  /** What the sound of each sentence is kept under. */
  names: string[];
}

@Injectable()
export class VoicesService {
  /** By what [nameOfAll] says. */
  private readonly making = new Map<string, { sounds: Promise<(Buffer | CannotSay)[]>; ahead: boolean }>();

  /** How often an engine was gone after what it was to read in one go, by its first name. Whether it [isGone] now is seen at the next try: one that was only off has nothing against the text. */
  private readonly failing = new Map<string, { times: number; isGone: boolean }>();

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

  /** For somebody who listens: rather as it was made before, without its stress or its paragraph, than not at all. */
  async heard(id: string, told: Told, correct: Correct): Promise<Buffer> {
    try {
      return await this.say(id, told, correct);
    } catch (error) {
      if (!(error instanceof ServiceUnavailableException)) throw error;
      const speaker = await this.speaker(id);
      const [kept] = await this.there(speaker.id, [told], correct, true);
      if (kept) return kept;
      throw error;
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
    const names = (await this.allNamesOf(speaker, all, correct)).flat();
    for (const name of new Set(names)) await this.said.forget(name);
  }

  /** Of each of [all], whether its sound is there. */
  async kept(id: string, all: Told[], correct: Correct = asWritten): Promise<boolean[]> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return all.map(() => false);
    const kept: boolean[] = [];
    for (const name of await this.namesOf(speaker, all, correct)) kept.push(await this.said.has(name));
    return kept;
  }

  /** The sound of each of [all] that is there, if only as it was made before. Nothing is made for it. */
  async there(id: string, all: Told[], correct: Correct, isHeard: boolean): Promise<(Buffer | null)[]> {
    const speaker = SPEAKERS.find((one) => one.id === id);
    if (!speaker) return all.map(() => null);
    const names = await this.allNamesOf(speaker, all, correct);
    return inTurn(all, async (_, at) => {
      for (const some of names) {
        const sound = await this.said.find(some[at], isHeard);
        if (sound) return sound;
      }
      return null;
    });
  }

  languageOf(id: string): string {
    return SPEAKERS.find((one) => one.id === id)?.language ?? '';
  }

  /** Whether the voice with this [id] reads a language whose stresses aren't written. */
  isStressed(id: string): boolean {
    return SPEAKERS.some((one) => one.id === id && isStressed(one));
  }

  private async namesOf(speaker: Speaker, all: Told[], correct: Correct): Promise<string[]> {
    const stresses = isStressed(speaker) ? await this.stresses.sofar(all.map(textOf)) : [];
    return namesWith(speaker, all, correct, stresses);
  }

  /** And what they were kept under before anybody told of paragraphs, and before all their stresses were known. */
  private async allNamesOf(speaker: Speaker, all: Told[], correct: Correct): Promise<string[][]> {
    const texts = all.map(textOf);
    return [
      ...[await this.namesOf(speaker, all, correct), await this.namesOf(speaker, texts, correct)],
      ...(isStressed(speaker) ? [namesWith(speaker, all, correct, this.stresses.byGrammar(texts))] : []),
      ...[all, texts].map((some) => namesWith(speaker, some, correct, [])),
    ];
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
    const { parts, names } = reading;
    const isApart = names.length > 1 && !this.making.has(nameOfAll(names)) && (await this.isApart(names));
    const kept = await this.said.find(names[at]);
    if (kept) return kept;
    const [only, place] = isApart ? [{ parts: [parts[at]], names: [names[at]] }, 0] : [reading, at];
    const made = (await this.madeOnce(speaker, only, ahead))[place];
    if (made instanceof CannotSay) throw made;
    return made;
  }

  /** Whether what was to be read in one go is rather read one by one: some of it is there already, or the engine doesn't manage. */
  private async isApart(names: string[]): Promise<boolean> {
    if ((this.failing.get(names[0])?.times ?? 0) >= MOST_FAILURES) return true;
    for (const name of names) if (await this.said.has(name)) return true;
    return false;
  }

  private madeOnce(speaker: Speaker, reading: Reading, ahead: boolean): Promise<(Buffer | CannotSay)[]> {
    const name = nameOfAll(reading.names);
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
  private async make(speaker: Speaker, { parts, names }: Reading, ahead: boolean): Promise<(Buffer | CannotSay)[]> {
    const keep = async (sound: Sound, at: number): Promise<Buffer> => {
      const made = await packed(sound, this.tools.ffmpegPath, speaker.gain);
      await this.said.keep(names[at], made);
      return made;
    };
    if (parts.length === 1) return [await keep(await this.alone(speaker, parts[0], ahead), 0)];
    const together = await this.inOneGo(speaker, parts, names[0], ahead);
    const all: (Buffer | CannotSay)[] = [];
    for (const [at, pieces] of parts.entries()) {
      try {
        all.push(await keep(together?.[at] ?? (await this.alone(speaker, pieces, ahead)), at));
      } catch (error) {
        if (!(error instanceof CannotSay)) throw error;
        this.failed(names[0], MOST_FAILURES, false);
        all.push(error);
      }
    }
    return all;
  }

  private failed(name: string, times: number, isGone: boolean): void {
    if (this.failing.size >= MOST_FAILING) this.failing.clear();
    this.failing.set(name, { times, isGone });
  }

  /** The sound of each sentence, read in one go. Null when that can't be, or nobody can tell where one ends. */
  private async inOneGo(speaker: Speaker, parts: Piece[][], name: string, ahead: boolean): Promise<Sound[] | null> {
    if (parts.some((pieces) => pieces.length !== 1)) return null;
    const before = this.failing.get(name);
    if (before?.isGone) await this.engine.answers(speaker);
    // Somebody else may have found the same: it is one failure for both.
    const times = before ? before.times + Number(before.isGone) : 0;
    if (before?.isGone) this.failed(name, times, false);
    if (times >= MOST_FAILURES) return null;
    const sentences = parts.map(([{ text }]) => (/[\p{L}\p{N}]$/u.test(text) ? `${text}.` : text));
    try {
      const sounds = partsOf(trimmed(await this.engine.say(sentences.join(' '), speaker, SEED, ahead)), sentences);
      this.failing.delete(name);
      return sounds && [...sounds.slice(0, -1), withPause(sounds[sounds.length - 1], parts[parts.length - 1][0].pause)];
    } catch (error) {
      if (error instanceof CannotSay) return null;
      if (error instanceof ServiceUnavailableException) this.failed(name, times, true);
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

/** The first sentence of what is read in one go may also be made alone. */
const nameOfAll = (names: string[]): string => (names.length > 1 ? `${names[0]} and more` : names[0]);

const withPause = ({ samples, rate }: Sound, pause: number): Sound => ({ samples: Buffer.concat([samples, silence(pause, rate)]), rate });

const asWritten = correcting([]);

const isStressed = ({ language }: Speaker): boolean => language === 'ru';

const about = ({ id, name, language, about }: Speaker): ServerVoice => ({ id, name, language, about });

/** So many files are read at once. */
const AT_ONCE = 32;

async function inTurn<T, R>(all: T[], what: (one: T, at: number) => Promise<R>): Promise<R[]> {
  const done: R[] = [];
  for (let from = 0; from < all.length; from += AT_ONCE)
    done.push(...(await Promise.all(all.slice(from, from + AT_ONCE).map((one, at) => what(one, from + at)))));
  return done;
}

/** What the sound of each of [all] is kept under. Those that are read in one go are looked at only once. */
function namesWith(speaker: Speaker, all: Told[], correct: Correct, stresses: Change[][]): string[] {
  let last: { paragraph: string[]; from: number; names: string[] } | null = null;
  const names: string[] = [];
  for (const [number, told] of all.entries()) {
    const known = last && typeof told !== 'string' && told.paragraph === last.paragraph ? last.names[told.at - last.from] : undefined;
    if (known) {
      names.push(known);
      continue;
    }
    const { reading, at } = readingOf(speaker, told, correct, stresses[number] ?? []);
    if (typeof told !== 'string') last = { paragraph: told.paragraph, from: told.at - at, names: reading.names };
    names.push(reading.names[at]);
  }
  return names;
}

/** What [speaker] reads in one go with the sentence [told], in which that is the one [at] this place. */
function readingOf(speaker: Speaker, told: Told, correct: Correct, stresses: Change[]): { reading: Reading; at: number } {
  const { from, texts } = readTogether(told, speaker.inOneGo ?? 0);
  const parts = texts.map((text, number) => {
    // Who stresses words reads one sentence at a time.
    const pieces = speaker.pieces(correct(text, stresses));
    const pause = pauseAfter(typeof told === 'string' ? told : { ...told, text, at: from + number }, speaker.language);
    const end = pieces.at(-1);
    // The phone cuts a very long sentence at a comma.
    if (end && pause !== null && !isCutShort(text)) end.pause = pause;
    return pieces;
  });
  const names = parts.length === 1 ? [digestOf(speaker, parts[0])] : digestsOf(speaker, parts);
  return { reading: { parts, names }, at: typeof told === 'string' ? 0 : told.at - from };
}

/** By what is said and how: when a rule changes, what it changes is made again, and nothing else. */
const digestOf = ({ request, recording, gain }: Speaker, pieces: Piece[], more: unknown[] = []) =>
  createHash('sha256')
    .update(JSON.stringify([SOUNDS_LIKE, request, pieces, ...(recording ? [recording, gain] : []), ...more]))
    .digest('hex');

/** For each of those that are read in one go: all of them are in its name. */
function digestsOf(speaker: Speaker, parts: Piece[][]): string[] {
  const all = digestOf(speaker, parts.flat(), [parts.map(({ length }) => length)]);
  return parts.map((_, at) => createHash('sha256').update(`${all} ${at}`).digest('hex'));
}
