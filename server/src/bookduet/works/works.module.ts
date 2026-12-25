import { Module } from '@nestjs/common';

import { WorksRepository } from './works.repository';
import { WorksService } from './works.service';

@Module({ providers: [WorksRepository, WorksService], exports: [WorksService] })
export class WorksModule {}
