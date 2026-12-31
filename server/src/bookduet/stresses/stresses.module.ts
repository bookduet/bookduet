import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';

import { Judge } from './judge';
import { stressesConfig } from './stresses.config';
import { StressesService } from './stresses.service';

@Module({ imports: [ConfigModule.forFeature(stressesConfig)], providers: [Judge, StressesService], exports: [StressesService] })
export class StressesModule {}
