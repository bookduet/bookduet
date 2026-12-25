import { Body, Controller, Get, HttpCode, HttpStatus, Param, Post, Put } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { DevicePlacesDto, PlacesAskedDto } from './places.dto';
import { PlacesService } from './places.service';

@ApiTags('bookduet')
@Controller('bookduet/places')
export class PlacesController {
  constructor(private readonly places: PlacesService) {}

  @Get(':key')
  list(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.places.ofKey(user.id, key);
  }

  @Put(':key')
  send(@CurrentUser() user: RequestUser, @Param('key') key: string, @Body() sent: DevicePlacesDto) {
    return this.places.putKey(user.id, key, sent.places);
  }

  /** Sends and lists at once, by the name of the book. */
  @Post()
  @HttpCode(HttpStatus.OK)
  ofBook(@CurrentUser() user: RequestUser, @Body() { book, now, places }: PlacesAskedDto) {
    return this.places.ofBook(user.id, book, now, places ?? []);
  }
}
