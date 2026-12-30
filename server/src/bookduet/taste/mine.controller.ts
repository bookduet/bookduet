import { Body, Controller, Get, HttpCode, HttpStatus, Param, Post, Put, Query } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { BringBackDto, ForYouAskedDto, KeptOutAskedDto, TasteChangeDto, WhyAskedDto } from './mine.dto';
import { MineService } from './mine.service';

/** The taste that the website keeps. The types of the answers are in `taste.ts` in `packages/types`. */
@ApiTags('bookduet')
@Controller('bookduet/taste')
export class MineController {
  constructor(private readonly mine: MineService) {}

  @Get()
  of(@CurrentUser() user: RequestUser) {
    return this.mine.of(user);
  }

  @Put()
  @HttpCode(HttpStatus.NO_CONTENT)
  change(@CurrentUser() user: RequestUser, @Body() change: TasteChangeDto) {
    return this.mine.change(user, change);
  }

  @Get('kept-out')
  keptOut(@CurrentUser() user: RequestUser, @Query() { text, skip }: KeptOutAskedDto) {
    return this.mine.keptOut(user, { text, skip: skip ?? 0 });
  }

  @Post('kept-out/back')
  @HttpCode(HttpStatus.NO_CONTENT)
  bringBack(@CurrentUser() user: RequestUser, @Body() which: BringBackDto) {
    return this.mine.bringBack(user, which);
  }

  @Get('why/:key')
  why(@CurrentUser() user: RequestUser, @Param('key') key: string, @Query() { language }: WhyAskedDto) {
    return this.mine.why(user, key, language);
  }

  @Get('for-you')
  forYou(@CurrentUser() user: RequestUser, @Query() { languages, language, mine }: ForYouAskedDto) {
    return this.mine.forYou(user, { languages: languages ?? [], language, mine: mine === 'true' });
  }
}
