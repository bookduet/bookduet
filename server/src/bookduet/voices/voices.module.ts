import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { AppSettingsModule } from '../../modules/app-settings/app-settings.module';
import { StressesModule } from '../stresses/stresses.module';
import { CorrectionsService } from './corrections.service';
import { Engine } from './engine';
import { Recordings } from './recordings';
import { Said } from './said';
import { voicesConfig } from './voices.config';
import { VoicesController } from './voices.controller';
import { VoicesService } from './voices.service';
import { VoicesSettings } from './voices.settings';

@Module({
  imports: [AppSettingsModule, ConfigModule.forFeature(voicesConfig), StressesModule],
  controllers: [VoicesController],
  providers: [VoicesService, CorrectionsService, VoicesSettings, Engine, Recordings, Said],
  exports: [VoicesService, CorrectionsService, VoicesSettings, Said],
})
export class VoicesModule {}
