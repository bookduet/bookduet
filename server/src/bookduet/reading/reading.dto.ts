import { Type } from 'class-transformer';
import {
  IsBoolean,
  IsIn,
  IsInt,
  IsISO8601,
  IsNotEmpty,
  IsNumber,
  IsOptional,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  registerDecorator,
  ValidateIf,
} from 'class-validator';

import type { ReadingSpan } from '@bookorbit/types';
import { isZone } from './days';

const SPANS: readonly ReadingSpan[] = ['week', 'month', 'year', 'all'];

/** A time zone as browsers name it, such as "Europe/London". */
const IsZone =
  () =>
  (target: object, propertyName: string): void =>
    registerDecorator({
      ...{ name: 'isZone', target: target.constructor, propertyName },
      validator: {
        validate: (value: unknown) => typeof value === 'string' && value.length <= 60 && isZone(value),
        defaultMessage: () => 'zone must be a time zone',
      },
    });

export class WeekAskedDto {
  /** Where the reader is, as their days are counted there. */
  @IsZone()
  zone: string;
}

class ReadingAskedDto extends WeekAskedDto {
  @IsOptional()
  @Matches(/^[\w-]{1,40}$/)
  source?: string;
}

export class StatsAskedDto extends ReadingAskedDto {
  @IsIn(SPANS)
  span: ReadingSpan;
}

export class FinishedAskedDto extends ReadingAskedDto {
  @IsOptional()
  @IsString()
  @MaxLength(200)
  text?: string;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(9999)
  year?: number;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  @Max(1_000_000)
  skip?: number;
}

class SaidOfBookDto {
  /** Null when the reader doesn't know the day. */
  @IsOptional()
  @Matches(/^\d{4}-\d\d-\d\d$/)
  @IsISO8601({ strict: true })
  finishedOn?: string | null;

  @IsOptional()
  @IsNumber()
  @Min(0.5)
  @Max(5)
  stars?: number | null;

  @IsOptional()
  @IsString()
  @MaxLength(40)
  key?: string;
}

/** A book that the server knows by its key, or one that only has a name. */
export class SaidBookDto extends SaidOfBookDto {
  @ValidateIf(({ key }: SaidBookDto) => !key)
  @IsString()
  @IsNotEmpty()
  @MaxLength(500)
  title?: string;

  @IsOptional()
  @IsString()
  @MaxLength(500)
  author?: string;
}

export class ReadBookChangeDto extends SaidOfBookDto {
  @IsOptional()
  @IsBoolean()
  counts?: boolean;
}
