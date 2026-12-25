import { Body, Controller, Get, HttpCode, HttpStatus, Put } from '@nestjs/common';
import { RouteConfig } from '@nestjs/platform-fastify';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { BackupDto } from './backup.dto';
import { BackupService, MOST_BYTES } from './backup.service';

@ApiTags('bookduet')
@Controller('bookduet/backup')
export class BackupController {
  constructor(private readonly backup: BackupService) {}

  @Get()
  // A zip doesn't get smaller.
  @RouteConfig({ compress: false })
  get(@CurrentUser() user: RequestUser) {
    return this.backup.get(user.id);
  }

  @Put()
  @HttpCode(HttpStatus.NO_CONTENT)
  @RouteConfig({ bodyLimit: MOST_BYTES })
  put(@CurrentUser() user: RequestUser, @Body() { at, replacing, body }: BackupDto) {
    return this.backup.put(user.id, at, replacing, body);
  }
}
