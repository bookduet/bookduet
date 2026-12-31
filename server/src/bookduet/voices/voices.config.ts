import { registerAs } from '@nestjs/config';

const address = (value?: string) => value?.trim().replace(/\/+$/, '') || undefined;

export const voicesConfig = registerAs('bookduetVoices', () => ({
  /** Where audio.cpp answers. Without it the server has no voices. */
  engineUrl: address(process.env.VOICES_URL),
  /** Where another one answers, on a graphics card, with the models that are too slow without. */
  cardUrl: address(process.env.VOICES_GPU_URL),
}));
