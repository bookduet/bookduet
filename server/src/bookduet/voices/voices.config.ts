import { registerAs } from '@nestjs/config';

export const voicesConfig = registerAs('bookduetVoices', () => ({
  /** Where audio.cpp answers. Without it the server has no voices. */
  engineUrl: process.env.VOICES_URL?.trim().replace(/\/+$/, '') || undefined,
}));
