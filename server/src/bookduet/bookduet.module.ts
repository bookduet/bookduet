import { Module } from '@nestjs/common';

import { AdviceModule } from './advice/advice.module';
import { Migrator } from './db/migrator';
import { TasteModule } from './taste/taste.module';

/** All that BookDuet adds to the server. */
@Module({ imports: [AdviceModule, TasteModule], providers: [Migrator] })
export class BookduetModule {}
