import { Body, Controller, HttpCode, HttpStatus, Post } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { PlacesAskedDto } from './places.dto';
import { PlacesService } from './places.service';

@ApiTags('bookduet')
@Controller('bookduet/places')
export class PlacesController {
  constructor(private readonly places: PlacesService) {}

  /** Sends and lists at once, by the name of the book. */
  @Post()
  @HttpCode(HttpStatus.OK)
  ofBook(@CurrentUser() user: RequestUser, @Body() { book, now, places, finished }: PlacesAskedDto) {
    return this.places.ofBook(user.id, book, now, places ?? [], finished ?? undefined);
  }
}
