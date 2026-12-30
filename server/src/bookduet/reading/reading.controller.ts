import { Body, Controller, Get, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put, Query } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { FinishedAskedDto, ReadBookChangeDto, SaidBookDto, StatsAskedDto, WeekAskedDto } from './reading.dto';
import { ReadingService } from './reading.service';
import { SaidService } from './said.service';

/** What somebody read, wherever they did. The types of the answers are in `reading.ts` in `packages/types`. */
@ApiTags('bookduet')
@Controller('bookduet/reading')
export class ReadingController {
  constructor(
    private readonly reading: ReadingService,
    private readonly said: SaidService,
  ) {}

  @Get('stats')
  stats(@CurrentUser() user: RequestUser, @Query() { span, zone, source }: StatsAskedDto) {
    return this.reading.stats(user, span, zone, source);
  }

  @Get('week')
  week(@CurrentUser() user: RequestUser, @Query() { zone }: WeekAskedDto) {
    return this.reading.week(user, zone);
  }

  @Get('finished')
  finished(@CurrentUser() user: RequestUser, @Query() { zone, text, year, source, skip }: FinishedAskedDto) {
    return this.reading.finished(user, zone, { text, year, source, skip });
  }

  @Post('finished')
  @HttpCode(HttpStatus.NO_CONTENT)
  add(@CurrentUser() user: RequestUser, @Body() book: SaidBookDto) {
    return this.said.add(user, book);
  }

  /** One that a history told of. */
  @Put('finished/:past')
  @HttpCode(HttpStatus.NO_CONTENT)
  change(@CurrentUser() user: RequestUser, @Param('past', ParseIntPipe) past: number, @Body() change: ReadBookChangeDto) {
    return this.said.change(user, past, change);
  }
}
