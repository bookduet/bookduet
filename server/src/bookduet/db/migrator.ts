import { Inject, Injectable, type OnModuleInit } from '@nestjs/common';

import { DB } from '../../db/db.module';
import type { Db } from './db';
import { migrateBookduet } from './migrate';

/** Runs at start. BookOrbit's own migrations have run by then: its container does so before it starts the server. */
@Injectable()
export class Migrator implements OnModuleInit {
  constructor(@Inject(DB) private readonly db: Db) {}

  onModuleInit(): Promise<void> {
    return migrateBookduet(this.db);
  }
}
