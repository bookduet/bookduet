import { Body, Controller, Delete, Get, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put } from '@nestjs/common';
import { RouteConfig } from '@nestjs/platform-fastify';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { AddDto, MakeDto, SettleDto } from './made.dto';
import { MadeService } from './made.service';

/** The longest books there are have about ten megabytes of text. */
const MOST_BYTES = 32 * 1024 * 1024;

/** Books that a voice reads ahead. The app names each by a digest of its text and the voice. */
@ApiTags('bookduet')
@Controller('bookduet/made')
export class MadeController {
  constructor(private readonly made: MadeService) {}

  @Get()
  list(@CurrentUser() user: RequestUser) {
    return this.made.list(user.id);
  }

  /** A book of the server's own libraries, whose text the server reads itself. */
  @Post()
  @HttpCode(HttpStatus.OK)
  add(@CurrentUser() user: RequestUser, @Body() book: AddDto) {
    return this.made.add(user, book);
  }

  @Get(':key/chapters/:number')
  textOf(@CurrentUser() user: RequestUser, @Param('key') key: string, @Param('number', ParseIntPipe) number: number) {
    return this.made.textOf(user.id, key, number);
  }

  @Get(':key/words')
  wordsOf(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.made.wordsOf(user.id, key);
  }

  @Put(':key/words')
  @HttpCode(HttpStatus.NO_CONTENT)
  settle(@CurrentUser() user: RequestUser, @Param('key') key: string, @Body() word: SettleDto) {
    return this.made.settle(user.id, key, word);
  }

  /** Begins, or goes on with one that was stopped. */
  @Put(':key')
  @HttpCode(HttpStatus.NO_CONTENT)
  @RouteConfig({ bodyLimit: MOST_BYTES })
  ask(@CurrentUser() user: RequestUser, @Param('key') key: string, @Body() book: MakeDto) {
    return this.made.ask(user.id, key, book);
  }

  @Post(':key/stop')
  @HttpCode(HttpStatus.NO_CONTENT)
  stop(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.made.stop(user.id, key);
  }

  /** For the website, which doesn't have its text. */
  @Post(':key/go')
  @HttpCode(HttpStatus.NO_CONTENT)
  goOn(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.made.goOn(user.id, key);
  }

  @Delete(':key')
  @HttpCode(HttpStatus.NO_CONTENT)
  remove(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.made.remove(user.id, key);
  }
}
