import { Transform, Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsIn,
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

import type { Order } from '../score/order';
import { languageOf } from '../works/names';

export const COUNTRY = /^[a-z]{2}$/i;

/** The title of a PDF may end in a zero character, which Postgres keeps in no text. */
const WithoutZeros = () => Transform(({ value }: { value: unknown }) => (typeof value === 'string' ? value.replaceAll('\0', '') : value));

export class BookNameDto {
  @WithoutZeros()
  @IsString()
  @MaxLength(1000)
  title: string;

  @WithoutZeros()
  @IsString()
  @MaxLength(1000)
  author: string;

  @IsOptional()
  @IsString()
  @MaxLength(40)
  isbn?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(40)
  language?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(40)
  key?: string | null;
}

export class BooksAskedDto {
  @IsArray()
  @ArrayMaxSize(2000)
  @ValidateNested({ each: true })
  @Type(() => BookNameDto)
  books: BookNameDto[];
}

export class ScoresAskedDto extends BooksAskedDto {
  /** False for many books nobody is looking at: only what is known already. */
  @IsOptional()
  @IsBoolean()
  look?: boolean | null;
}

export class SitesAskedDto {
  @ValidateNested()
  @Type(() => BookNameDto)
  @IsNotEmpty()
  book: BookNameDto;

  @IsOptional()
  @IsBoolean()
  again?: boolean | null;
}

export class OffersAskedDto {
  @ValidateNested()
  @Type(() => BookNameDto)
  @IsNotEmpty()
  book: BookNameDto;

  @Matches(COUNTRY)
  country: string;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(50)
  @IsString({ each: true })
  shops?: string[];
}

/** The app sends "en,ru", and nothing for every language. A word that is no language, as a file may have it, is left out. */
const Languages = () =>
  Transform(({ value }: { value: unknown }) =>
    typeof value === 'string' ? [...new Set(value.split(',').flatMap((each) => languageOf(each) ?? []))] : value,
  );

export class SearchAskedDto {
  @IsString()
  @IsNotEmpty()
  @MaxLength(200)
  text: string;

  @IsOptional()
  @Matches(COUNTRY)
  country?: string;

  @IsOptional()
  @Languages()
  @ArrayMaxSize(20)
  @IsString({ each: true })
  languages?: string[];
}

export class BestAskedDto {
  @IsOptional()
  @IsString()
  @MaxLength(100)
  genre?: string;

  @IsOptional()
  @IsIn(['loved', 'highest', 'gems'])
  order?: Order;

  /** One site's own list. */
  @IsOptional()
  @IsString()
  @MaxLength(100)
  from?: string;

  @IsOptional()
  @Languages()
  @ArrayMaxSize(20)
  @IsString({ each: true })
  languages?: string[];

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  @Max(1_000_000_000)
  atLeast?: number;

  @IsOptional()
  @IsIn(['true', 'false'])
  audio?: string;

  /** How many of the list the reader has already seen. */
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  @Max(1_000_000)
  skip?: number;
}

export class AuthorsAskedDto {
  @IsOptional()
  @IsString()
  @MaxLength(100)
  genre?: string;
}

export class AuthorAskedDto {
  @IsString()
  @IsNotEmpty()
  @MaxLength(300)
  name: string;
}

export class SeriesAskedDto extends AuthorAskedDto {
  @IsString()
  @MaxLength(300)
  author: string;
}

export class BestsellersAskedDto {
  @Matches(COUNTRY)
  country: string;
}

export class SourceChangeDto {
  @IsOptional()
  @IsBoolean()
  on?: boolean | null;

  @IsOptional()
  @IsBoolean()
  lists?: boolean | null;

  /** Empty for the reader's own again. */
  @IsOptional()
  @Matches(/^([a-z]{2})?$/i)
  country?: string | null;

  /** Empty to sign out. */
  @IsOptional()
  @IsString()
  @MaxLength(4000)
  token?: string | null;
}
