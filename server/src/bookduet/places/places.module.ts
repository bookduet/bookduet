import { Module } from '@nestjs/common';

import { WorksModule } from '../works/works.module';
import { PlacesController } from './places.controller';
import { PlacesService } from './places.service';

@Module({ imports: [WorksModule], controllers: [PlacesController], providers: [PlacesService] })
export class PlacesModule {}
