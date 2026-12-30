import { Module } from '@nestjs/common';

import { HistoryModule } from '../history/history.module';
import { ShelfModule } from '../shelf/shelf.module';
import { WorksModule } from '../works/works.module';
import { ReadingController } from './reading.controller';
import { ReadingRepository } from './reading.repository';
import { ReadingService } from './reading.service';
import { SaidService } from './said.service';
import { StarsRepository } from './stars.repository';

@Module({
  imports: [HistoryModule, ShelfModule, WorksModule],
  controllers: [ReadingController],
  providers: [ReadingService, ReadingRepository, SaidService, StarsRepository],
  exports: [ReadingService, SaidService, StarsRepository],
})
export class ReadingModule {}
