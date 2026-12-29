import { Body, Controller, Get, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { DropAnswerDto, DropLibraryDto } from './drop.dto';
import { OwnerService } from './owner.service';

@ApiTags('bookduet')
@Controller('bookduet/drops')
export class DropController {
  constructor(private readonly owner: OwnerService) {}

  @Get()
  get(@CurrentUser() user: RequestUser) {
    return this.owner.get(user);
  }

  @Put('library')
  @HttpCode(HttpStatus.NO_CONTENT)
  choose(@CurrentUser() user: RequestUser, @Body() { libraryId }: DropLibraryDto) {
    return this.owner.choose(user, libraryId);
  }

  @Post('questions/:id')
  @HttpCode(HttpStatus.NO_CONTENT)
  answer(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number, @Body() { same }: DropAnswerDto) {
    return this.owner.answer(user, id, same);
  }
}
