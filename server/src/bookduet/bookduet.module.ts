import { Module } from '@nestjs/common';

import { AdviceModule } from './advice/advice.module';
import { Migrator } from './db/migrator';

/** All that BookDuet adds to the server. */
@Module({ imports: [AdviceModule], providers: [Migrator] })
export class BookduetModule {}
