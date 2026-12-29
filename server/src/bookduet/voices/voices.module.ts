import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { AppSettingsModule } from '../../modules/app-settings/app-settings.module';
import { Engine } from './engine';
import { Said } from './said';
import { voicesConfig } from './voices.config';
import { VoicesController } from './voices.controller';
import { VoicesService } from './voices.service';
import { VoicesSettings } from './voices.settings';

@Module({
  imports: [AppSettingsModule, ConfigModule.forFeature(voicesConfig)],
  controllers: [VoicesController],
  providers: [VoicesService, VoicesSettings, Engine, Said],
  exports: [VoicesService, VoicesSettings, Said],
})
export class VoicesModule {}
