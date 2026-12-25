import type { Config } from 'drizzle-kit';

export default {
  schema: './src/bookduet/db/schema.ts',
  out: './src/bookduet/db/migrations',
  dialect: 'postgresql',
} satisfies Config;
