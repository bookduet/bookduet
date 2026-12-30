import { Module } from '@nestjs/common';

import { TextsModule } from '../texts/texts.module';
import { VoicesModule } from '../voices/voices.module';
import { MadeController } from './made.controller';
import { MadeRepository } from './made.repository';
import { MadeService } from './made.service';
import { RoomService } from './room.service';

@Module({ imports: [VoicesModule, TextsModule], controllers: [MadeController], providers: [MadeService, MadeRepository, RoomService] })
export class MadeModule {}
