import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  ArrayNotEmpty,
  IsArray,
  IsBoolean,
  IsInt,
  IsNotEmpty,
  IsOptional,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateNested,
} from 'class-validator';

import { MOST_SAID, NAME } from '../voices/voices.dto';

/** A book of the server's own libraries. */
export class AddDto {
  @IsInt()
  @Min(1)
  @Max(2 ** 31 - 1)
  bookId: number;

  /** The id of one of the server's voices. */
  @IsString()
  @IsNotEmpty()
  voice: string;

  @IsBoolean()
  atNight: boolean;
}

const A_NUMBER = 2 ** 31 - 1;

/** How a word is said where it stands. */
export class SettleDto {
  @IsInt()
  @Min(0)
  @Max(A_NUMBER)
  chapter: number;

  @IsInt()
  @Min(0)
  @Max(A_NUMBER)
  sentence: number;

  /** Where in the sentence it begins. */
  @IsInt()
  @Min(0)
  @Max(A_NUMBER)
  at: number;

  /** One of its readings. */
  @IsString()
  @MaxLength(100)
  said: string;
}

export class ChapterDto {
  @IsOptional()
  @IsString()
  @MaxLength(1000)
  title?: string | null;

  @IsArray()
  @ArrayMaxSize(100_000)
  @IsString({ each: true })
  @IsNotEmpty({ each: true })
  @MaxLength(MOST_SAID, { each: true })
  sentences: string[];

  /** How many of them each paragraph has. */
  @IsOptional()
  @IsArray()
  @ArrayMaxSize(100_000)
  @IsInt({ each: true })
  @Min(1, { each: true })
  @Max(100_000, { each: true })
  paragraphs?: number[];
}

export class MakeDto {
  @IsString()
  @MaxLength(1000)
  title: string;

  @IsString()
  @MaxLength(1000)
  author: string;

  /** The id of one of the server's voices. */
  @IsString()
  @IsNotEmpty()
  voice: string;

  /** The app's own name for the text, whoever reads it: for the words that are corrected in it. */
  @IsOptional()
  @IsString()
  @Matches(NAME)
  book?: string;

  /** Only while the house sleeps. */
  @IsBoolean()
  atNight: boolean;

  @IsArray()
  @ArrayNotEmpty()
  @ArrayMaxSize(10_000)
  @ValidateNested({ each: true })
  @Type(() => ChapterDto)
  chapters: ChapterDto[];
}
