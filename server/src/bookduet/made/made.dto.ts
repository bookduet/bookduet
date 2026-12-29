import { Type } from 'class-transformer';
import { ArrayMaxSize, ArrayNotEmpty, IsArray, IsBoolean, IsNotEmpty, IsOptional, IsString, MaxLength, ValidateNested } from 'class-validator';

import { MOST_SAID } from '../voices/voices.controller';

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
