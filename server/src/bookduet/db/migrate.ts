import { existsSync } from 'node:fs';
import { join } from 'node:path';
import { migrate } from 'drizzle-orm/node-postgres/migrator';

import type { Db } from './db';

// Beside this file in the source. Nest's build copies them with the `src` before their path, and the code without it.
const FOLDERS = [join(__dirname, 'migrations'), join(__dirname, '../../src/bookduet/db/migrations')];

/**
 * Brings our tables up to date. They have a folder and a journal of their own: BookOrbit's skips every migration older
 * than the last one applied, so one shared journal would lose theirs or ours.
 */
export async function migrateBookduet(db: Db): Promise<void> {
  const migrationsFolder = FOLDERS.find((folder) => existsSync(folder));
  if (!migrationsFolder) throw new Error("BookDuet's migrations are missing from this build");
  await migrate(db, { migrationsFolder, migrationsSchema: 'drizzle', migrationsTable: 'bookduet_migrations' });
}
