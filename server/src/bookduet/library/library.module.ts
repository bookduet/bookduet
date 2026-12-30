import { Module } from '@nestjs/common';

import { InfoModule } from '../info/info.module';
import { WorksModule } from '../works/works.module';
import { LibraryController } from './library.controller';
import { LibraryRepository } from './library.repository';
import { LibraryService } from './library.service';
import { LinksService } from './links.service';

@Module({
  imports: [WorksModule, InfoModule],
  controllers: [LibraryController],
  providers: [LibraryService, LinksService, LibraryRepository],
  exports: [LibraryService],
})
export class LibraryModule {}
