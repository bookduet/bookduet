import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { Engine } from './engine';
import { Said } from './said';
import { voicesConfig } from './voices.config';
import { VoicesController } from './voices.controller';
import { VoicesService } from './voices.service';

@Module({
  imports: [ConfigModule.forFeature(voicesConfig)],
  controllers: [VoicesController],
  providers: [VoicesService, Engine, Said],
  exports: [VoicesService],
})
export class VoicesModule {}
