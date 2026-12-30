import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsInt,
  IsISO8601,
  IsNotEmpty,
  IsNumber,
  IsOptional,
  IsPositive,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  NotEquals,
  ValidateNested,
} from 'class-validator';

import { BookNameDto } from '../advice/advice.dto';
import { LIMITS } from '../history/files/limits';
import { SAID } from '../history/past';

const DAY = /^\d{4}-\d{2}-\d{2}$/;
const KEY = 40;
/** The last moment that JavaScript knows. */
const LAST_TIME = 8.64e15;

class SittingDto {
  @IsInt()
  @Min(1)
  @Max(LAST_TIME)
  startedAt: number;

  @IsInt()
  @Min(1)
  @Max(LAST_TIME)
  endedAt: number;

  @IsInt()
  @Min(1)
  @Max(2 * 86_400_000)
  millis: number;

  @IsBoolean()
  heard: boolean;
}

class SharedBookDto {
  @IsString()
  @IsNotEmpty()
  @MaxLength(LIMITS.letters)
  title: string;

  @IsString()
  @MaxLength(LIMITS.letters)
  author: string;

  @IsBoolean()
  finished: boolean;

  @IsBoolean()
  opened: boolean;

  @IsBoolean()
  forChildren: boolean;

  @IsBoolean()
  counts: boolean;

  @IsArray()
  @ArrayMaxSize(100)
  @IsString({ each: true })
  genres: string[];

  @IsArray()
  @ArrayMaxSize(LIMITS.rows)
  @ValidateNested({ each: true })
  @Type(() => SittingDto)
  sittings: SittingDto[];

  @IsOptional()
  @IsString()
  @MaxLength(KEY)
  isbn?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(LIMITS.letters)
  series?: string | null;

  @IsOptional()
  @Matches(DAY)
  @IsISO8601({ strict: true })
  startedOn?: string | null;

  @IsOptional()
  @Matches(DAY)
  @IsISO8601({ strict: true })
  finishedOn?: string | null;

  @IsOptional()
  @IsNumber()
  @Min(0)
  @Max(5)
  stars?: number | null;

  @IsOptional()
  @IsInt()
  @Min(0)
  @Max(1e9)
  minutes?: number | null;

  @IsOptional()
  @IsString()
  @MaxLength(KEY)
  key?: string | null;
}

export class SharedHistoryDto {
  @IsString()
  @IsNotEmpty()
  @MaxLength(KEY)
  format: string;

  @IsString()
  @MaxLength(LIMITS.letters)
  name: string;

  @IsBoolean()
  buys: boolean;

  @IsArray()
  @ArrayMaxSize(LIMITS.books)
  @ValidateNested({ each: true })
  @Type(() => SharedBookDto)
  books: SharedBookDto[];
}

/** What was said by hand has an address of its own. */
export class NewHistoryDto extends SharedHistoryDto {
  @NotEquals(SAID)
  declare format: string;
}

export class ChangedHistoryDto extends SharedHistoryDto {
  @IsString()
  @MaxLength(100)
  based: string;
}

export class OpinionsAskedDto {
  @IsArray()
  @ArrayMaxSize(LIMITS.books)
  @ValidateNested({ each: true })
  @Type(() => BookNameDto)
  books: BookNameDto[];
}

class OpinionDto {
  @IsString()
  @MaxLength(KEY)
  key: string;

  @IsBoolean()
  isOut: boolean;

  /** Half a one, too: a site may give that. */
  @IsOptional()
  @IsNumber()
  @IsPositive()
  @Max(5)
  stars?: number | null;
}

export class OpinionsDto {
  @IsArray()
  @ArrayMaxSize(LIMITS.books)
  @ValidateNested({ each: true })
  @Type(() => OpinionDto)
  books: OpinionDto[];
}

export class SharedHomeDto {
  /** A newer app may have parts that nobody knows here. */
  @IsArray()
  @ArrayMaxSize(100)
  @IsString({ each: true })
  @MaxLength(50, { each: true })
  parts: string[];
}
