import { Body, Controller, Delete, Get, HttpCode, HttpStatus, Param, Post, Put, StreamableFile } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { Permission } from '@bookorbit/types';
import { CurrentUser } from '../../common/decorators/current-user.decorator';
import { RequirePermission } from '../../common/decorators/require-permission.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { CorrectionsService } from './corrections.service';
import { CorrectionDto, CorrectionNumberDto, ReadingsDto, SayDto, VoiceSettingsDto } from './voices.dto';
import { VoicesService } from './voices.service';

export const SOUND = 'audio/ogg';

/** The app takes a book of any format apart, and asks for one sentence after another. */
@ApiTags('bookduet')
@Controller('bookduet/voices')
export class VoicesController {
  constructor(
    private readonly voices: VoicesService,
    private readonly corrections: CorrectionsService,
  ) {}

  @Get()
  list() {
    return this.voices.list();
  }

  @Get('settings')
  @RequirePermission(Permission.ManageAppSettings)
  settings() {
    return this.voices.settings();
  }

  @Put('settings')
  @RequirePermission(Permission.ManageAppSettings)
  choose(@Body() chosen: VoiceSettingsDto) {
    return this.voices.choose(chosen);
  }

  @Get('corrections')
  corrected(@CurrentUser() user: RequestUser) {
    return this.corrections.list(user.id);
  }

  @Put('corrections')
  @HttpCode(HttpStatus.NO_CONTENT)
  correct(@CurrentUser() user: RequestUser, @Body() correction: CorrectionDto) {
    return this.corrections.set(user.id, correction);
  }

  @Delete('corrections/:number')
  @HttpCode(HttpStatus.NO_CONTENT)
  takeBack(@CurrentUser() user: RequestUser, @Param() { number }: CorrectionNumberDto) {
    return this.corrections.remove(user.id, number);
  }

  /** Not a GET: what somebody reads has no place in an address, which ends up in logs. */
  @Post(':id/readings')
  @HttpCode(HttpStatus.OK)
  async readings(@CurrentUser() user: RequestUser, @Param('id') id: string, @Body() { word, book }: ReadingsDto) {
    return { now: await this.corrections.now(user.id, word, book), readings: await this.voices.readings(id, word) };
  }

  @Get(':id/sample')
  async sample(@Param('id') id: string) {
    return new StreamableFile(await this.voices.sample(id), { type: SOUND });
  }

  @Post(':id/say')
  @HttpCode(HttpStatus.OK)
  async say(@CurrentUser() user: RequestUser, @Param('id') id: string, @Body() { text, paragraph, at = 0, next, book, tried }: SayDto) {
    const correct = await this.corrections.of(user.id, book, tried);
    return new StreamableFile(await this.voices.heard(id, paragraph?.[at] === text ? { text, paragraph, at, next: next ?? null } : text, correct), {
      type: SOUND,
    });
  }
}
