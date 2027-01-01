import type { VoiceSettingsUpdate } from '@bookorbit/types';
import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsIn,
  IsInt,
  IsNotEmpty,
  IsObject,
  IsOptional,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateNested,
} from 'class-validator';

import { SPEAKERS } from './catalogue';
import { MOST_AROUND } from './told';

/** The app cuts its sentences shorter than that. */
export const MOST_SAID = 1000;

/** What the app names a book by: a digest of its text. */
export const NAME = /^[\w-]{1,200}$/;
/** Something to say, and no character that Postgres refuses. */
const HAS_WORDS = /^(?=[^\p{L}\p{N}]*[\p{L}\p{N}])[^\0]*$/u;

/** A word to be said otherwise. */
export class SaidDto {
  @IsString()
  @MaxLength(100)
  @Matches(HAS_WORDS)
  word: string;

  @IsString()
  @MaxLength(200)
  @Matches(HAS_WORDS)
  said: string;
}

export class CorrectionDto extends SaidDto {
  /** The app's own name for the text of one book. Without it the word is said so in all books. */
  @IsOptional()
  @IsString()
  @Matches(NAME)
  book?: string;

  /** The title of that book, for the list. */
  @IsOptional()
  @IsString()
  @MaxLength(1000)
  @Matches(/^[^\0]*$/)
  title?: string;
}

/** Which one to take back. */
export class CorrectionNumberDto {
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(2 ** 31 - 1)
  number: number;
}

export class ReadingsDto {
  @IsString()
  @MaxLength(100)
  @Matches(HAS_WORDS)
  word: string;

  @IsOptional()
  @IsString()
  @Matches(NAME)
  book?: string;
}

export class SayDto {
  /** A sentence. The app sends the next ones ahead. */
  @IsString()
  @IsNotEmpty()
  @MaxLength(MOST_SAID)
  text: string;

  /** The paragraph that it is in, or the hundred sentences of it around this one, which is the one [at] this place. */
  @IsOptional()
  @IsArray()
  @ArrayMaxSize(MOST_AROUND)
  @IsString({ each: true })
  @IsNotEmpty({ each: true })
  @MaxLength(MOST_SAID, { each: true })
  paragraph?: string[];

  @IsOptional()
  @IsInt()
  @Min(0)
  @Max(MOST_AROUND)
  at?: number;

  /** What comes after that paragraph in the chapter. */
  @IsOptional()
  @IsString()
  @MaxLength(MOST_SAID)
  next?: string;

  /** The app's own name for the book, for the words that are corrected in it. */
  @IsOptional()
  @IsString()
  @Matches(NAME)
  book?: string;

  /** Just to hear it once. */
  @IsOptional()
  @IsObject()
  @ValidateNested()
  @Type(() => SaidDto)
  tried?: SaidDto;
}

export class VoiceSettingsDto implements VoiceSettingsUpdate {
  @IsBoolean()
  isOn: boolean;

  @IsBoolean()
  onlyAtNight: boolean;

  @IsInt()
  @Min(1)
  @Max(10_000)
  gigabytes: number;

  @IsIn(SPEAKERS.map(({ id }) => id), { each: true })
  voices: string[];
}
