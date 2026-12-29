import { registerAs } from '@nestjs/config';
import { join, resolve } from 'node:path';

/** Where people put books for the server to sort in. */
export const dropConfig = registerAs('drop', () => ({
  path: resolve(process.env.BOOKDUET_DROP_PATH?.trim() || join(process.env.APP_DATA_PATH ?? '/data', 'drop')),
}));
