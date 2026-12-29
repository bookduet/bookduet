import { IsBoolean, IsInt, Min } from 'class-validator';

export class DropLibraryDto {
  @IsInt()
  @Min(1)
  libraryId: number;
}

export class DropAnswerDto {
  @IsBoolean()
  same: boolean;
}
