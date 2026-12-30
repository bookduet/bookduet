import { Body, Controller, Delete, Get, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put } from '@nestjs/common';
import { RouteConfig } from '@nestjs/platform-fastify';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { OpinionsService } from './opinions.service';
import { ChangedHistoryDto, NewHistoryDto, OpinionsAskedDto, OpinionsDto, SharedHomeDto } from './shared.dto';
import { SharedService } from './shared.service';

/** A history of fifty thousand books, or of a hundred thousand times that somebody read. */
const MOST_BYTES = 32 * 1024 * 1024;

@ApiTags('bookduet')
@Controller('bookduet/shared')
export class SharedController {
  constructor(
    private readonly shared: SharedService,
    private readonly opinions: OpinionsService,
  ) {}

  @Get()
  now(@CurrentUser() user: RequestUser) {
    return this.shared.now(user);
  }

  @Post('histories')
  @HttpCode(HttpStatus.OK)
  @RouteConfig({ bodyLimit: MOST_BYTES })
  begin(@CurrentUser() user: RequestUser, @Body() history: NewHistoryDto) {
    return this.shared.keep(user, history);
  }

  @Get('histories/:id')
  one(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.shared.one(user, id);
  }

  @Put('histories/:id')
  @RouteConfig({ bodyLimit: MOST_BYTES })
  keep(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number, @Body() history: ChangedHistoryDto) {
    return this.shared.keep(user, history, id);
  }

  @Delete('histories/:id')
  @HttpCode(HttpStatus.NO_CONTENT)
  remove(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.shared.remove(user, id);
  }

  @Get('said')
  allSaid(@CurrentUser() user: RequestUser) {
    return this.shared.allSaid(user);
  }

  @Put('said')
  @RouteConfig({ bodyLimit: MOST_BYTES })
  keepSaid(@CurrentUser() user: RequestUser, @Body() said: ChangedHistoryDto) {
    return this.shared.keepSaid(user, said);
  }

  /** Asks what these books are called here, too. */
  @Post('opinions')
  @HttpCode(HttpStatus.OK)
  @RouteConfig({ bodyLimit: MOST_BYTES })
  allOpinions(@CurrentUser() user: RequestUser, @Body() { books }: OpinionsAskedDto) {
    return this.opinions.of(user, books);
  }

  @Put('opinions')
  @RouteConfig({ bodyLimit: MOST_BYTES })
  keepOpinions(@CurrentUser() user: RequestUser, @Body() { books }: OpinionsDto) {
    return this.opinions.keep(user, books);
  }

  @Put('home')
  @HttpCode(HttpStatus.NO_CONTENT)
  keepHome(@CurrentUser() user: RequestUser, @Body() { parts }: SharedHomeDto) {
    return this.shared.keepHome(user, parts);
  }
}
