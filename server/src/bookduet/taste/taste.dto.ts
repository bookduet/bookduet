import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsIn,
  IsInt,
  IsNotEmpty,
  IsNumber,
  IsOptional,
  IsString,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateNested,
} from 'class-validator';

import { BookNameDto, COUNTRY } from '../advice/advice.dto';

export class PastDto {
  @ValidateNested()
  @Type(() => BookNameDto)
  @IsNotEmpty()
  book: BookNameDto;

  @IsOptional()
  @IsNumber()
  @Min(0)
  @Max(5)
  stars?: number | null;

  @IsOptional()
  @IsBoolean()
  finished?: boolean;

  @IsOptional()
  @IsInt()
  at?: number | null;
}

export class NamedDto {
  @IsIn(['Genre', 'Author', 'Theme'])
  kind: 'Genre' | 'Author' | 'Theme';

  @IsString()
  @MaxLength(300)
  name: string;
}

/** The app leaves out what the reader never said. */
export class TasteDto {
  @IsOptional()
  @IsString()
  @MaxLength(5000)
  words?: string;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(1000)
  @ValidateNested({ each: true })
  @Type(() => NamedDto)
  likes?: NamedDto[];

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(1000)
  @ValidateNested({ each: true })
  @Type(() => NamedDto)
  never?: NamedDto[];

  @IsOptional()
  @IsInt()
  @Min(0)
  @Max(3)
  popular?: number;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(2000)
  @ValidateNested({ each: true })
  @Type(() => PastDto)
  past?: PastDto[];

  /** Keys of books. */
  @IsOptional()
  @IsArray()
  @ArrayMaxSize(50_000)
  @IsString({ each: true })
  @MaxLength(40, { each: true })
  hidden?: string[];
}

export class SuggestionsAskedDto {
  @ValidateNested()
  @Type(() => TasteDto)
  @IsNotEmpty()
  taste: TasteDto;

  @Matches(COUNTRY)
  country: string;

  @IsArray()
  @ArrayMaxSize(100)
  @IsString({ each: true })
  @MaxLength(40, { each: true })
  languages: string[];

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(2000)
  @ValidateNested({ each: true })
  @Type(() => BookNameDto)
  among?: BookNameDto[] | null;
}
