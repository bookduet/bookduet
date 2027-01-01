import type { IncomingHttpHeaders } from 'node:http';

import { Body, Controller, Delete, Get, Headers, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put, Res } from '@nestjs/common';
import { RouteConfig } from '@nestjs/platform-fastify';
import { ApiTags } from '@nestjs/swagger';
import type { FastifyReply } from 'fastify';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { planFileResponse } from '../../common/utils/file-range.utils';
import { SOUND } from '../voices/voices.controller';
import { ChaptersService } from './chapters.service';
import { AddDto, MakeDto, SettleDto } from './made.dto';
import { MadeService } from './made.service';

/** The longest books there are have about ten megabytes of text. */
const MOST_BYTES = 32 * 1024 * 1024;

/** Books that a voice reads ahead. The app names each by a digest of its text and the voice. */
@ApiTags('bookduet')
@Controller('bookduet/made')
export class MadeController {
  constructor(
    private readonly made: MadeService,
    private readonly chapters: ChaptersService,
  ) {}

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

  /** A book for programs that don't have its text. Each of its chapters is one sound. */
  @Get(':key')
  indexOf(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.chapters.index(user.id, key);
  }

  @Get(':key/chapters/:number/times')
  timesOf(@CurrentUser() user: RequestUser, @Param('key') key: string, @Param('number', ParseIntPipe) number: number) {
    return this.chapters.times(user.id, key, number);
  }

  /** Any part of it, so that a player can begin anywhere. */
  @Get(':key/chapters/:number/sound')
  async soundOf(
    @CurrentUser() user: RequestUser,
    @Param('key') key: string,
    @Param('number', ParseIntPipe) number: number,
    @Headers() headers: IncomingHttpHeaders,
    @Res() reply: FastifyReply,
  ) {
    const there = await this.chapters.sound(user.id, key, number);
    if (!there) return reply.status(204).send();
    const { sound, version } = there;
    const etag = `"${version}"`;
    const { range, 'if-range': ifRange, 'if-none-match': ifNoneMatch } = headers;
    const plan = planFileResponse(sound.length, { etag, lastModified: '' }, { range, ifRange: ifRange as string, ifNoneMatch });
    reply.headers({ 'accept-ranges': 'bytes', etag, 'cache-control': 'private, no-cache' });
    if (plan.kind === 'not-modified') return reply.status(304).send();
    if (plan.kind === 'unsatisfiable') return reply.status(416).header('content-range', `bytes */${sound.length}`).send();
    reply.type(SOUND);
    if (plan.kind === 'full') return reply.send(sound);
    const { start, end } = plan;
    return reply
      .status(206)
      .header('content-range', `bytes ${start}-${end}/${sound.length}`)
      .send(sound.subarray(start, end + 1));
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
