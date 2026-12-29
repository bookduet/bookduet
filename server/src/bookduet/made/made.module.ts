import { Module } from '@nestjs/common';

import { VoicesModule } from '../voices/voices.module';
import { MadeController } from './made.controller';
import { MadeRepository } from './made.repository';
import { MadeService } from './made.service';

@Module({ imports: [VoicesModule], controllers: [MadeController], providers: [MadeService, MadeRepository] })
export class MadeModule {}
