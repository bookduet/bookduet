import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsIn,
  IsInt,
  IsNotEmpty,
  IsOptional,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateIf,
  ValidateNested,
} from 'class-validator';

import { BestAskedDto } from '../advice/advice.dto';
import { NamedDto } from './taste.dto';

class LikingDto extends NamedDto {
  @IsNotEmpty()
  declare name: string;
}

export class TasteChangeDto {
  @ValidateIf(({ words }: TasteChangeDto) => words !== undefined)
  @IsString()
  @MaxLength(5000)
  words?: string;

  @ValidateIf(({ likes }: TasteChangeDto) => likes !== undefined)
  @IsArray()
  @ArrayMaxSize(200)
  @ValidateNested({ each: true })
  @Type(() => LikingDto)
  likes?: LikingDto[];

  @ValidateIf(({ never }: TasteChangeDto) => never !== undefined)
  @IsArray()
  @ArrayMaxSize(200)
  @ValidateNested({ each: true })
  @Type(() => LikingDto)
  never?: LikingDto[];

  @ValidateIf(({ popular }: TasteChangeDto) => popular !== undefined)
  @IsInt()
  @Min(0)
  @Max(3)
  popular?: number;
}

export class KeptOutAskedDto {
  @IsOptional()
  @IsString()
  @MaxLength(200)
  text?: string;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  @Max(1_000_000)
  skip?: number;
}

/** The key of a book that the reader refused, or the number of one in a history. */
export class BringBackDto {
  @ValidateIf(({ past }: BringBackDto) => past === undefined)
  @IsString()
  @MaxLength(40)
  key?: string;

  @IsOptional()
  @IsInt()
  past?: number;
}

const LANGUAGE = /^[a-z]{2}$/;

export class WhyAskedDto {
  /** Of the website, for the names of genres. */
  @IsOptional()
  @Matches(LANGUAGE)
  language?: string;
}

export class ForYouAskedDto extends BestAskedDto {
  /** Of the website, for the names of genres. */
  @IsOptional()
  @Matches(LANGUAGE)
  language?: string;

  /** Only what the reader has. */
  @IsOptional()
  @IsIn(['true', 'false'])
  mine?: string;
}
