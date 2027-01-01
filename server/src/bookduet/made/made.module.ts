import { Module } from '@nestjs/common';

import { StressesModule } from '../stresses/stresses.module';
import { TextsModule } from '../texts/texts.module';
import { VoicesModule } from '../voices/voices.module';
import { ChaptersService } from './chapters.service';
import { MadeController } from './made.controller';
import { MadeRepository } from './made.repository';
import { MadeService } from './made.service';
import { RoomService } from './room.service';

@Module({
  imports: [VoicesModule, TextsModule, StressesModule],
  controllers: [MadeController],
  providers: [MadeService, ChaptersService, MadeRepository, RoomService],
})
export class MadeModule {}
