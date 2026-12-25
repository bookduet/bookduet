import { Module } from '@nestjs/common';

import { AdviceModule } from '../advice/advice.module';
import { InfoModule } from '../info/info.module';
import { WorksModule } from '../works/works.module';
import { TasteController } from './taste.controller';
import { TasteRepository } from './taste.repository';
import { TasteService } from './taste.service';

@Module({
  imports: [WorksModule, InfoModule, AdviceModule],
  controllers: [TasteController],
  providers: [TasteService, TasteRepository],
})
export class TasteModule {}
