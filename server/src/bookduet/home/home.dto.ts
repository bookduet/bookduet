import { Type } from 'class-transformer';
import { ArrayUnique, IsArray, IsIn, IsNotEmpty, IsOptional, IsString, Matches, MaxLength, ValidateNested } from 'class-validator';

import { HOME_PARTS, type HomePart } from '@bookorbit/types';

class HomeListDto {
  @Matches(/^[a-z]{2}$/i)
  country: string;

  @IsString()
  @IsNotEmpty()
  @MaxLength(200)
  id: string;
}

export class HomeArrangementDto {
  @IsArray()
  @ArrayUnique()
  @IsIn(HOME_PARTS, { each: true })
  parts: HomePart[];

  @IsOptional()
  @ValidateNested()
  @Type(() => HomeListDto)
  list?: HomeListDto;
}
