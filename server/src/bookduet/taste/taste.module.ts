import { Module } from '@nestjs/common';

import { AdviceModule } from '../advice/advice.module';
import { HistoryModule } from '../history/history.module';
import { InfoModule } from '../info/info.module';
import { ReadingModule } from '../reading/reading.module';
import { ShelfModule } from '../shelf/shelf.module';
import { WebsiteModule } from '../website/website.module';
import { WorksModule } from '../works/works.module';
import { MineController } from './mine.controller';
import { MineRepository } from './mine.repository';
import { MineService } from './mine.service';
import { TasteController } from './taste.controller';
import { TasteRepository } from './taste.repository';
import { TasteService } from './taste.service';

@Module({
  imports: [WorksModule, InfoModule, AdviceModule, ShelfModule, WebsiteModule, HistoryModule, ReadingModule],
  controllers: [TasteController, MineController],
  providers: [TasteService, TasteRepository, MineService, MineRepository],
  exports: [MineRepository],
})
export class TasteModule {}
