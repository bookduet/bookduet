import { Body, Controller, Get, HttpCode, HttpStatus, Param, Post, Put, StreamableFile } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { Permission } from '@bookorbit/types';
import { RequirePermission } from '../../common/decorators/require-permission.decorator';
import { SayDto, VoiceSettingsDto } from './voices.dto';
import { VoicesService } from './voices.service';

const SOUND = 'audio/ogg';

/** The app takes a book of any format apart, and asks for one sentence after another. */
@ApiTags('bookduet')
@Controller('bookduet/voices')
export class VoicesController {
  constructor(private readonly voices: VoicesService) {}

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

  @Get(':id/sample')
  async sample(@Param('id') id: string) {
    return new StreamableFile(await this.voices.sample(id), { type: SOUND });
  }

  @Post(':id/say')
  @HttpCode(HttpStatus.OK)
  async say(@Param('id') id: string, @Body() { text }: SayDto) {
    return new StreamableFile(await this.voices.say(id, text), { type: SOUND });
  }
}
