import { Body, Controller, HttpCode, HttpStatus, Post } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { KeyReadSafe } from '../../common/decorators/api-key-policy.decorator';
import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { SuggestionsAskedDto } from './taste.dto';
import { TasteService } from './taste.service';

@ApiTags('bookduet')
@Controller('bookduet')
export class TasteController {
  constructor(private readonly taste: TasteService) {}

  @Post('suggestions')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  suggestions(@CurrentUser() user: RequestUser, @Body() asked: SuggestionsAskedDto) {
    return this.taste.suggestions(user.id, asked);
  }
}
