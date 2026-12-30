import { Module } from '@nestjs/common';

import { AdviceModule } from './advice/advice.module';
import { BackupModule } from './backup/backup.module';
import { DropModule } from './drop/drop.module';
import { Migrator } from './db/migrator';
import { HistoryModule } from './history/history.module';
import { HomeModule } from './home/home.module';
import { LibraryModule } from './library/library.module';
import { MadeModule } from './made/made.module';
import { PlacesModule } from './places/places.module';
import { ReadingModule } from './reading/reading.module';
import { SharedModule } from './shared/shared.module';
import { TasteModule } from './taste/taste.module';
import { VoicesModule } from './voices/voices.module';
import { WebsiteModule } from './website/website.module';

/** All that BookDuet adds to the server. */
@Module({
  imports: [
    AdviceModule,
    LibraryModule,
    TasteModule,
    PlacesModule,
    BackupModule,
    DropModule,
    VoicesModule,
    MadeModule,
    WebsiteModule,
    HistoryModule,
    ReadingModule,
    HomeModule,
    SharedModule,
  ],
  providers: [Migrator],
})
export class BookduetModule {}
