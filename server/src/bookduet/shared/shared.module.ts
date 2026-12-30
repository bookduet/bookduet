import { Module } from '@nestjs/common';

import { BookModule } from '../../modules/book/book.module';
import { HistoryModule } from '../history/history.module';
import { ReadingModule } from '../reading/reading.module';
import { ShelfModule } from '../shelf/shelf.module';
import { TasteModule } from '../taste/taste.module';
import { WorksModule } from '../works/works.module';
import { OpinionsService } from './opinions.service';
import { SharedController } from './shared.controller';
import { SharedRepository } from './shared.repository';
import { SharedService } from './shared.service';

@Module({
  imports: [HistoryModule, ReadingModule, ShelfModule, TasteModule, WorksModule, BookModule],
  controllers: [SharedController],
  providers: [SharedService, OpinionsService, SharedRepository],
})
export class SharedModule {}
