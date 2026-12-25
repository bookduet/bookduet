import { Type } from 'class-transformer';
import { ArrayMaxSize, IsArray, IsIn, IsInt, IsNotEmpty, IsNumber, IsOptional, IsString, Max, MaxLength, Min, ValidateNested } from 'class-validator';

import { BookNameDto } from '../advice/advice.dto';

/** The last moment JavaScript and the database both know how to write. */
const LAST_TIME = 8.64e15 / 100;

/** Answered as it was sent: a field without a value is left out. */
export interface DevicePlace {
  device: string;
  name: string;
  kind: 'text' | 'audio';
  fraction: number;
  at?: string;
  page?: number;
  chapter?: string;
  seenAt: number;
}

export class DevicePlaceDto {
  @IsString()
  @IsNotEmpty()
  @MaxLength(100)
  device: string;

  @IsString()
  @MaxLength(200)
  name: string;

  @IsIn(['text', 'audio'])
  kind: 'text' | 'audio';

  @IsNumber()
  @Min(0)
  @Max(1)
  fraction: number;

  @IsOptional()
  @IsString()
  @MaxLength(2000)
  at?: string | null;

  @IsOptional()
  @IsInt()
  @Min(0)
  @Max(10_000_000)
  page?: number | null;

  @IsOptional()
  @IsString()
  @MaxLength(1000)
  chapter?: string | null;

  @IsInt()
  @Min(0)
  @Max(LAST_TIME)
  seenAt: number;
}

export class DevicePlacesDto {
  @IsArray()
  @ArrayMaxSize(100)
  @ValidateNested({ each: true })
  @Type(() => DevicePlaceDto)
  places: DevicePlaceDto[];
}

export class PlacesAskedDto {
  @ValidateNested()
  @Type(() => BookNameDto)
  @IsNotEmpty()
  book: BookNameDto;

  /** The time on the reader's device. */
  @IsInt()
  @Min(0)
  @Max(LAST_TIME)
  now: number;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(100)
  @ValidateNested({ each: true })
  @Type(() => DevicePlaceDto)
  places?: DevicePlaceDto[];
}
