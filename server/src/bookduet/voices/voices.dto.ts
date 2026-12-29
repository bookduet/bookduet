import type { VoiceSettingsUpdate } from '@bookorbit/types';
import { IsBoolean, IsIn, IsInt, IsNotEmpty, IsString, Max, MaxLength, Min } from 'class-validator';

import { SPEAKERS } from './catalogue';

/** The app cuts its sentences shorter than that. */
export const MOST_SAID = 1000;

export class SayDto {
  /** A sentence. The app sends the next ones ahead. */
  @IsString()
  @IsNotEmpty()
  @MaxLength(MOST_SAID)
  text: string;
}

export class VoiceSettingsDto implements VoiceSettingsUpdate {
  @IsBoolean()
  isOn: boolean;

  @IsBoolean()
  onlyAtNight: boolean;

  @IsInt()
  @Min(1)
  @Max(10_000)
  gigabytes: number;

  @IsIn(SPEAKERS.map(({ id }) => id), { each: true })
  voices: string[];
}
