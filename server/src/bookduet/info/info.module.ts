import { Module } from '@nestjs/common';

import { MetadataFetchModule } from '../../modules/metadata-fetch/metadata-fetch.module';
import { WorksModule } from '../works/works.module';
import { ChoicesService } from './choices.service';
import { BUILT_IN, InfoSources } from './info-sources';
import { InfoRepository } from './info.repository';
import { InfoService } from './info.service';
import { Sites, WEB, web } from './sites';
import { SOURCES } from './sources';

@Module({
  imports: [WorksModule, MetadataFetchModule],
  providers: [
    ...SOURCES,
    { provide: BUILT_IN, inject: SOURCES, useFactory: (...sources: unknown[]) => sources },
    { provide: WEB, useValue: web },
    Sites,
    InfoSources,
    ChoicesService,
    InfoRepository,
    InfoService,
  ],
  exports: [InfoService],
})
export class InfoModule {}
