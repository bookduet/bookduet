import { Body, Controller, ForbiddenException, Get, HttpCode, HttpStatus, Put } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';
import { IsBoolean } from 'class-validator';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { LibraryService } from './library.service';

export class LibraryChangeDto {
  @IsBoolean()
  on: boolean;
}

/** It is one work for the whole server, so only its owner sees and changes it. */
@ApiTags('bookduet')
@Controller('bookduet/library')
export class LibraryController {
  constructor(private readonly library: LibraryService) {}

  @Get()
  get(@CurrentUser() user: RequestUser) {
    ownerOnly(user);
    return this.library.state();
  }

  @Put()
  @HttpCode(HttpStatus.NO_CONTENT)
  put(@CurrentUser() user: RequestUser, @Body() { on }: LibraryChangeDto) {
    ownerOnly(user);
    return this.library.turn(on);
  }
}

function ownerOnly(user: RequestUser): void {
  if (!user.isSuperuser) throw new ForbiddenException('Only the owner of the server can do this');
}
