import { createHash } from 'node:crypto';

import { ConflictException, Injectable, NotFoundException } from '@nestjs/common';

import type { MadeChapter, MadeIndex, MadeTimes } from '@bookorbit/types';
import { CorrectionsService } from '../voices/corrections.service';
import { A_SECOND, joined, lengthOf, skippedIn } from '../voices/ogg';
import { placed } from '../voices/told';
import { VoicesService } from '../voices/voices.service';
import { MadeRepository, type Row } from './made.repository';
import { mostGaps } from './room.service';

const MS = A_SECOND / 1000;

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
    private readonly voices: VoicesService,
    private readonly corrections: CorrectionsService,
  ) {}

  async index(userId: number, key: string): Promise<MadeIndex> {
    const row = await this.row(userId, key);
    const { title, author, voice, state } = row;
    const begins = beginningsOf(await this.repository.lettersOf(row.id));
    const chapters: MadeChapter[] = [];
    for (const [number, { title }] of row.chapters.entries()) {
      const chapter = await this.chapterOf(row, number, false);
      const about = { number, ...(title === null ? {} : { title }), fraction: begins.of(number) };
      chapters.push(chapter ? { ...about, isWhole: true, ms: startsIn(chapter).ms, version: versionOf(chapter) } : { ...about, isWhole: false });
    }
    return { key, title, author, voice, language: this.voices.languageOf(voice), state, chapters };
  }

  async sound(userId: number, key: string, number: number): Promise<{ sound: Buffer; version: string }> {
    const chapter = await this.whole(await this.row(userId, key), number, true);
    return { sound: joined(soundsIn(chapter)), version: versionOf(chapter) };
  }

  async times(userId: number, key: string, number: number): Promise<MadeTimes> {
    const row = await this.row(userId, key);
    const chapter = await this.whole(row, number, false);
    const begins = beginningsOf(await this.repository.lettersOf(row.id));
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
    if (!row) throw new NotFoundException('There is no such book');
    return row;
  }

  private async whole(row: Row, number: number, isHeard: boolean): Promise<Chapter> {
    if (!row.chapters[number]) throw new NotFoundException('There is no such chapter');
    const chapter = await this.chapterOf(row, number, isHeard);
    if (!chapter) throw new ConflictException('Not all of this chapter is made');
    return chapter;
  }

  /** Null while some of it is still to be made, or is gone. */
  private async chapterOf({ id, userId, voice, book, chapters }: Row, number: number, isHeard: boolean): Promise<Chapter | null> {
    if (chapters[number].made < chapters[number].sentences) return null;
    const { sentences, paragraphs } = await this.repository.chapterOf(id, number);
    const sounds = await this.voices.there(voice, placed(sentences, paragraphs), await this.corrections.of(userId, book), isHeard);
    const some = sounds.filter(Boolean).length;
    return some && sentences.length - some <= mostGaps(sentences.length) ? { sentences, sounds } : null;
  }
}

const soundsIn = ({ sounds }: Chapter): Buffer[] => sounds.filter((sound) => sound !== null);

/** When each sentence begins, and how long all of them are. */
function startsIn(chapter: Chapter): { starts: number[]; ms: number } {
  const starts: number[] = [];
  let samples = 0;
  for (const sound of chapter.sounds) {
    starts.push(Math.round(samples / MS));
    if (sound) samples += lengthOf(sound);
  }
  return { starts, ms: Math.round((samples - skippedIn(soundsIn(chapter)[0])) / MS) };
}

const digestOf = (text: string): string => createHash('sha256').update(text).digest('hex');

function versionOf({ sounds }: Chapter): string {
  const digest = createHash('sha256');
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
