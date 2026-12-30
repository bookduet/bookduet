import { Body, Controller, Get, HttpCode, HttpStatus, Put } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { HomeArrangementDto } from './home.dto';
import { HomeService } from './home.service';

/** What Home has besides what other pages have too. The types of the answers are in `home.ts` in `packages/types`. */
@ApiTags('bookduet')
@Controller('bookduet/home')
export class HomeController {
  constructor(private readonly home: HomeService) {}

  @Get()
  arrangement(@CurrentUser() user: RequestUser) {
    return this.home.arrangement(user.id);
  }

  @Put()
  @HttpCode(HttpStatus.NO_CONTENT)
  arrange(@CurrentUser() user: RequestUser, @Body() arrangement: HomeArrangementDto) {
    return this.home.arrange(user.id, arrangement);
  }

  @Get('last-open')
  async lastOpen(@CurrentUser() user: RequestUser) {
    return { books: await this.home.lastOpen(user) };
  }

  @Get('next')
  async next(@CurrentUser() user: RequestUser) {
    return { parts: await this.home.next(user) };
  }

  @Get('added')
  async added(@CurrentUser() user: RequestUser) {
    return { books: await this.home.added(user) };
  }

  @Get('wanted')
  async wanted(@CurrentUser() user: RequestUser) {
    return { books: await this.home.wanted(user) };
  }

  @Get('authors')
  async byAuthorsRead(@CurrentUser() user: RequestUser) {
    return { books: await this.home.byAuthorsRead(user) };
  }
}
