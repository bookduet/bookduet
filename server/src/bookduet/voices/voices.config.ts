import { registerAs } from '@nestjs/config';

const address = (value?: string) => value?.trim().replace(/\/+$/, '') || undefined;

const addresses = (value = '') => value.split(',').flatMap((one) => address(one) ?? []);

export const voicesConfig = registerAs('bookduetVoices', () => ({
  /** Where audio.cpp answers. Without it the server has no voices. */
  engineUrl: address(process.env.VOICES_URL),
  /** Where others answer, with a graphics card or on a Mac, with the models that are too slow without. The first that can is asked. */
  cardUrls: addresses(process.env.VOICES_GPU_URL),
}));
