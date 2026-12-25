import { IsBoolean, IsInt, IsNotEmpty, IsString, Max, Min } from 'class-validator';

export class BackupDto {
  @IsInt()
  @Min(0)
  @Max(Number.MAX_SAFE_INTEGER)
  at: number;

  /** The reader agreed that it takes the place of another phone's. */
  @IsBoolean()
  replacing: boolean;

  /** A zip, in Base64. */
  @IsString()
  @IsNotEmpty()
  body: string;
}
