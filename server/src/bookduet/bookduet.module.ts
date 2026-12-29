import { Module } from '@nestjs/common';

import { AdviceModule } from './advice/advice.module';
import { BackupModule } from './backup/backup.module';
import { DropModule } from './drop/drop.module';
import { Migrator } from './db/migrator';
import { LibraryModule } from './library/library.module';
import { PlacesModule } from './places/places.module';
import { TasteModule } from './taste/taste.module';
import { VoicesModule } from './voices/voices.module';

/** All that BookDuet adds to the server. */
@Module({ imports: [AdviceModule, LibraryModule, TasteModule, PlacesModule, BackupModule, DropModule, VoicesModule], providers: [Migrator] })
export class BookduetModule {}
