import { Body, Controller, Get, HttpCode, HttpStatus, Param, Post, StreamableFile } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';
import { IsNotEmpty, IsString, MaxLength } from 'class-validator';

import { VoicesService } from './voices.service';

/** The app cuts its sentences shorter than that. */
export const MOST_SAID = 1000;

export class SayDto {
  /** A sentence. The app sends the next ones ahead. */
  @IsString()
  @IsNotEmpty()
  @MaxLength(MOST_SAID)
  text: string;
}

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
