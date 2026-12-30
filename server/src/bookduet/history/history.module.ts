import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { storageConfig } from '../../config/config';
import { AdviceModule } from '../advice/advice.module';
import { InfoModule } from '../info/info.module';
import { ShelfModule } from '../shelf/shelf.module';
import { WebsiteModule } from '../website/website.module';
import { WorksModule } from '../works/works.module';
import { HistoryController } from './history.controller';
import { HistoryRepository } from './history.repository';
import { HistoryService } from './history.service';
import { Turns } from './turns';

@Module({
  imports: [ConfigModule.forFeature(storageConfig), WorksModule, InfoModule, AdviceModule, ShelfModule, WebsiteModule],
  controllers: [HistoryController],
  providers: [HistoryService, HistoryRepository, Turns],
  exports: [HistoryRepository, HistoryService, Turns],
})
export class HistoryModule {}
