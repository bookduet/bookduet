import { Module } from '@nestjs/common';

import { InfoModule } from '../info/info.module';
import { WorksModule } from '../works/works.module';
import { AdviceController } from './advice.controller';
import { AdviceRepository } from './advice.repository';
import { AdviceService } from './advice.service';

@Module({
  imports: [WorksModule, InfoModule],
  controllers: [AdviceController],
  providers: [AdviceService, AdviceRepository],
  exports: [AdviceService],
})
export class AdviceModule {}
