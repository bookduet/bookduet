import { Module } from '@nestjs/common';

import { InfoModule } from '../info/info.module';
import { ReadingModule } from '../reading/reading.module';
import { ShelfModule } from '../shelf/shelf.module';
import { WebsiteModule } from '../website/website.module';
import { WorksModule } from '../works/works.module';
import { HomeController } from './home.controller';
import { HomeRepository } from './home.repository';
import { HomeService } from './home.service';

@Module({
  imports: [InfoModule, ReadingModule, ShelfModule, WebsiteModule, WorksModule],
  controllers: [HomeController],
  providers: [HomeService, HomeRepository],
})
export class HomeModule {}
