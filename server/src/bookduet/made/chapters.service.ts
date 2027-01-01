import { createHash } from 'node:crypto';

import { ConflictException, Injectable, NotFoundException } from '@nestjs/common';

import type { MadeChapter, MadeIndex, MadeTimes } from '@bookorbit/types';
import { CorrectionsService } from '../voices/corrections.service';
import { A_SECOND, joined, lengthOf, skippedIn } from '../voices/ogg';
import { placed } from '../voices/told';
import { VoicesService } from '../voices/voices.service';
import { MadeRepository, type Row } from './made.repository';
import { MadeService } from './made.service';

const MS = A_SECOND / 1000;

/** Raise it when the same sentences are joined otherwise. */
const JOINED_LIKE = 1;

/** The sound of a chapter, sentence by sentence. One that nobody can say has none. */
interface Chapter {
  sentences: string[];
  sounds: (Buffer | null)[];
}

/** Chapters as one sound each, for whoever has no text of the book. They are put together when they are asked for: that takes less than a tenth of a second, and nothing has to be kept twice. */
@Injectable()
export class ChaptersService {
  constructor(
    private readonly repository: MadeRepository,
    private readonly made: MadeService,
    private readonly voices: VoicesService,
    private readonly corrections: CorrectionsService,
  ) {}

  async index(userId: number, key: string): Promise<MadeIndex> {
    const row = await this.row(userId, key);
    const { title, author, voice } = row;
    const begins = await this.beginnings(row);
    const chapters: MadeChapter[] = [];
    for (const [number, { title }] of row.chapters.entries()) {
      const chapter = await this.chapterOf(row, number, false);
      const about = { number, ...(title === null ? {} : { title }), fraction: begins.of(number) };
      chapters.push(chapter ? { ...about, isWhole: true, ms: startsIn(chapter).ms, version: versionOf(chapter) } : { ...about, isWhole: false });
    }
    return { key, title, author, voice, language: this.voices.languageOf(voice), state: this.made.stateOf(row), chapters };
  }

  /** Null when there is nothing to hear in it. */
  async sound(userId: number, key: string, number: number): Promise<{ sound: Buffer; version: string } | null> {
    const chapter = await this.whole(await this.row(userId, key), number, true);
    const sounds = soundsIn(chapter);
    return sounds.length ? { sound: joined(sounds), version: versionOf(chapter) } : null;
  }

  async times(userId: number, key: string, number: number): Promise<MadeTimes> {
    const row = await this.row(userId, key);
    const chapter = await this.whole(row, number, false);
    const begins = await this.beginnings(row);
    const { starts, ms } = startsIn(chapter);
    let letters = 0;
    const sentences = chapter.sentences.map((text, at) => {
      const fraction = begins.of(number, letters);
      letters += [...text].length;
      return { at: `said:${number}:${at}:${digestOf(text).slice(0, 16)}`, ms: starts[at], fraction };
    });
    return { version: versionOf(chapter), ms, sentences };
  }

  private async row(userId: number, key: string): Promise<Row> {
    const row = (await this.repository.of(userId)).find((one) => one.key === key);
    if (!row) throw noBook();
    return row;
  }

  private async beginnings({ id, chapters }: Row) {
    const letters = await this.repository.lettersOf(id);
    if (letters.length !== chapters.length) throw noBook();
    return beginningsOf(letters);
  }

  private async whole(row: Row, number: number, isHeard: boolean): Promise<Chapter> {
    if (!row.chapters[number]) throw new NotFoundException('There is no such chapter');
    const chapter = await this.chapterOf(row, number, isHeard);
    if (!chapter) throw new ConflictException('Not all of this chapter is made');
    return chapter;
  }

  /** Null while some of it is still to be made, or is gone. */
  private async chapterOf({ id, userId, voice, book, chapters }: Row, number: number, isHeard: boolean): Promise<Chapter | null> {
    const { made, sentences: all, mute = [] } = chapters[number];
    if (made < all) return null;
    const { sentences, paragraphs } = await this.repository.chapterOf(id, number);
    if (sentences.length !== all) throw noBook();
    const sounds = await this.voices.there(voice, placed(sentences, paragraphs), await this.corrections.of(userId, book), isHeard);
    const missing = sounds.findIndex((sound, at) => !sound && !mute.includes(at));
    if (missing < 0) return { sentences, sounds };
    this.made.lost(id, number, missing);
    return null;
  }
}

/** Also when somebody removes it just now. */
const noBook = () => new NotFoundException('There is no such book');

const soundsIn = ({ sounds }: Chapter): Buffer[] => sounds.filter((sound) => sound !== null);

/** When each sentence begins, and how long all of them are. */
function startsIn(chapter: Chapter): { starts: number[]; ms: number } {
  const starts: number[] = [];
  let samples = 0;
  for (const sound of chapter.sounds) {
    starts.push(Math.round(samples / MS));
    if (sound) samples += lengthOf(sound);
  }
  const [first] = soundsIn(chapter);
  const ms = first ? Math.round((samples - skippedIn(first)) / MS) : 0;
  return { starts: starts.map((start) => Math.min(start, ms)), ms };
}

const digestOf = (text: string): string => createHash('sha256').update(text).digest('hex');

function versionOf({ sounds }: Chapter): string {
  const digest = createHash('sha256').update(`${JOINED_LIKE}`);
  for (const sound of sounds) digest.update(sound ?? '-');
  return digest.digest('hex').slice(0, 32);
}

/** Where chapters begin in a book, each with so many [letters]. */
function beginningsOf(letters: number[]): { of(chapter: number, after?: number): number } {
  const all = Math.max(
    1,
    letters.reduce((sum, many) => sum + many, 0),
  );
  const before = letters.map((_, at) => letters.slice(0, at).reduce((sum, many) => sum + many, 0));
  return { of: (chapter, after = 0) => (before[chapter] + after) / all };
}
