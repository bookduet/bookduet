import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { audioToolsConfig, storageConfig } from '../../config/config';
import { AppSettingsModule } from '../../modules/app-settings/app-settings.module';
import { BookDockModule } from '../../modules/book-dock/book-dock.module';
import { MetadataModule } from '../../modules/metadata/metadata.module';
import { UploadModule } from '../../modules/upload/upload.module';
import { BookMergeModule } from '../../modules/book-merge/book-merge.module';
import { DropController } from './drop.controller';
import { dropConfig } from './drop.config';
import { DropRepository } from './drop.repository';
import { DropService } from './drop.service';
import { FilingService } from './filing.service';
import { OwnerService } from './owner.service';

@Module({
  imports: [
    ConfigModule.forFeature(dropConfig),
    ConfigModule.forFeature(audioToolsConfig),
    ConfigModule.forFeature(storageConfig),
    AppSettingsModule,
    BookDockModule,
    UploadModule,
    MetadataModule,
    BookMergeModule,
  ],
  controllers: [DropController],
  providers: [DropService, FilingService, OwnerService, DropRepository],
})
export class DropModule {}
