import { Transform, Type } from 'class-transformer';
import { ArrayMaxSize, IsArray, IsBoolean, IsIn, IsInt, IsNotEmpty, IsOptional, IsString, Matches, Max, MaxLength, Min } from 'class-validator';

import type { HistoryColumns, HistoryGroup, HistoryOrder } from '@bookorbit/types';

const GROUPS: readonly HistoryGroup[] = ['Read', 'Started', 'Children', 'Unopened'];
const ORDERS: readonly HistoryOrder[] = ['date', 'title', 'author', 'time'];

/** The number of a column, from 0. */
const IsColumn =
  () =>
  (target: object, name: string): void => {
    for (const has of [IsOptional(), Type(() => Number), IsInt(), Min(0), Max(500)]) has(target, name);
  };

/** What the reader said is in a table. Without a title the server finds out what the file is. */
export class ColumnsDto {
  @IsColumn()
  title?: number;

  @IsColumn()
  author?: number;

  @IsColumn()
  stars?: number;

  @IsOptional()
  @Type(() => Number)
  @IsIn([5, 10, 100])
  outOf?: number;

  @IsColumn()
  finished?: number;

  @IsOptional()
  @IsIn(['true', 'false'])
  dayFirst?: 'true' | 'false';

  @IsColumn()
  isbn?: number;
}

export function columnsIn({ title, author, stars, outOf, finished, dayFirst, isbn }: ColumnsDto): HistoryColumns | undefined {
  if (title === undefined) return undefined;
  return {
    ...{ title, author: author ?? null, stars: stars ?? null, outOf: outOf ?? 5 },
    ...{ finished: finished ?? null, dayFirst: dayFirst !== 'false', isbn: isbn ?? null },
  };
}

export class ProfileNameDto {
  @Transform(({ value }: { value: unknown }) => (typeof value === 'string' ? value.trim() : value))
  @IsString()
  @IsNotEmpty()
  @MaxLength(200)
  name: string;
}

export class ProfileDto extends ProfileNameDto {
  /** Without it the account is the one of the reader's key. */
  @IsOptional()
  @Matches(/^\w{1,40}$/)
  id?: string;
}

export class HistoryPageDto {
  @IsOptional()
  @IsIn(GROUPS)
  group?: HistoryGroup;

  @IsOptional()
  @IsString()
  @MaxLength(200)
  text?: string;

  @IsOptional()
  @IsIn(ORDERS)
  order?: HistoryOrder;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  @Max(1_000_000)
  skip?: number;
}

/** These books, or a whole group. */
export class CountsDto {
  @IsOptional()
  @IsArray()
  @ArrayMaxSize(1000)
  @IsInt({ each: true })
  books?: number[];

  @IsOptional()
  @IsIn(GROUPS)
  group?: HistoryGroup;

  @IsBoolean()
  counts: boolean;
}

export class SettleDto {
  /** The key of the right one. Without it the book stays as the file has it. */
  @IsOptional()
  @IsString()
  @MaxLength(40)
  key?: string | null;
}
