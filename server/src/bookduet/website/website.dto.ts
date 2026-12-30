import type { BookMark } from '@bookorbit/types';
import { Type } from 'class-transformer';
import { ArrayMaxSize, IsArray, IsBoolean, IsIn, IsInt, IsISO31661Alpha2, IsNumber, IsOptional, Max, Min } from 'class-validator';

import { BestAskedDto } from '../advice/advice.dto';

export class BestRatedAskedDto extends BestAskedDto {
  /** The least score out of 5. */
  @IsOptional()
  @Type(() => Number)
  @IsNumber()
  @Min(1)
  @Max(5)
  above?: number;

  /** Only what the reader has. */
  @IsOptional()
  @IsIn(['true', 'false'])
  mine?: string;

  /** Only what some site gives away. */
  @IsOptional()
  @IsIn(['true', 'false'])
  free?: string;
}

export class MarkDto {
  @IsIn(['Want', 'Read', 'Never', null])
  mark: BookMark | null;
}

export class LibraryScoresAskedDto {
  @IsArray()
  @ArrayMaxSize(500)
  @IsInt({ each: true })
  bookIds: number[];
}

export class WebsiteChoiceDto {
  @IsOptional()
  @IsBoolean()
  showsRatings?: boolean;

  /** What the browser says. Kept only when nothing is known. */
  @IsOptional()
  @IsISO31661Alpha2()
  country?: string;
}
