import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { audioToolsConfig, storageConfig } from '../../config/config';
import { BookDockModule } from '../../modules/book-dock/book-dock.module';
import { dropConfig } from './drop.config';
import { DropRepository } from './drop.repository';
import { DropService } from './drop.service';

@Module({
  imports: [ConfigModule.forFeature(dropConfig), ConfigModule.forFeature(audioToolsConfig), ConfigModule.forFeature(storageConfig), BookDockModule],
  providers: [DropService, DropRepository],
})
export class DropModule {}
