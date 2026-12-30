import { Module } from '@nestjs/common';

import { AdviceModule } from '../advice/advice.module';
import { InfoModule } from '../info/info.module';
import { LibraryModule } from '../library/library.module';
import { ShelfModule } from '../shelf/shelf.module';
import { WorksModule } from '../works/works.module';
import { ShownService } from './shown.service';
import { WebsiteController } from './website.controller';
import { WebsiteRepository } from './website.repository';
import { WebsiteService } from './website.service';

@Module({
  imports: [WorksModule, InfoModule, AdviceModule, LibraryModule, ShelfModule],
  controllers: [WebsiteController],
  providers: [WebsiteService, ShownService, WebsiteRepository],
  exports: [ShownService],
})
export class WebsiteModule {}
