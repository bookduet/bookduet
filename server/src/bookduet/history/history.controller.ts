import { createWriteStream } from 'node:fs';
import { mkdir, mkdtemp, rm } from 'node:fs/promises';
import { join } from 'node:path';
import { pipeline } from 'node:stream/promises';
import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  HttpStatus,
  Inject,
  OnModuleInit,
  Param,
  ParseIntPipe,
  Post,
  Put,
  Query,
  Req,
} from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';
import { ApiTags } from '@nestjs/swagger';

import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { MultipartRequest } from '../../common/types/multipart-request';
import type { RequestUser } from '../../common/types/request-user';
import { storageConfig } from '../../config/config';
import { LIMITS } from './files/limits';
import { ColumnsDto, columnsIn, CountsDto, HistoryPageDto, ProfileDto, ProfileNameDto, SettleDto } from './history.dto';
import { HistoryService } from './history.service';

/** What a reader read elsewhere. The types of the answers are in `history.ts` in `packages/types`. */
@ApiTags('bookduet')
@Controller('bookduet/history')
export class HistoryController implements OnModuleInit {
  private readonly folder: string;

  constructor(
    private readonly history: HistoryService,
    @Inject(storageConfig.KEY) storage: ConfigType<typeof storageConfig>,
  ) {
    this.folder = join(storage.appDataPath, 'bookduet-history');
  }

  /** What is here now was being read when the server was stopped. */
  async onModuleInit(): Promise<void> {
    await rm(this.folder, { recursive: true, force: true });
  }

  @Get()
  async all(@CurrentUser() user: RequestUser) {
    return { histories: await this.history.all(user) };
  }

  /** The file is only here while it is read. */
  @Post('files')
  @HttpCode(HttpStatus.OK)
  async bringFile(@CurrentUser() user: RequestUser, @Req() request: MultipartRequest, @Query() columns: ColumnsDto) {
    const sent = await request.file({ limits: { fileSize: LIMITS.bytes, files: 1 } });
    if (!sent) throw new BadRequestException('No file provided');
    await mkdir(this.folder, { recursive: true });
    const folder = await mkdtemp(join(this.folder, 'one-'));
    try {
      const at = join(folder, 'file');
      await pipeline(sent.file, createWriteStream(at));
      return await this.history.bringFile(user, at, sent.filename, folder, columnsIn(columns));
    } finally {
      await rm(folder, { recursive: true, force: true });
    }
  }

  @Get('accounts/:site')
  findProfile(@CurrentUser() user: RequestUser, @Param('site') site: string, @Query() { name }: ProfileNameDto) {
    return this.history.findProfile(user, site, name);
  }

  @Post('accounts/:site')
  @HttpCode(HttpStatus.OK)
  bringAccount(@CurrentUser() user: RequestUser, @Param('site') site: string, @Body() profile: ProfileDto) {
    return this.history.bringAccount(user, site, profile);
  }

  @Get(':id')
  details(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.history.details(user, id);
  }

  @Get(':id/books')
  books(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number, @Query() { group, text, order, skip }: HistoryPageDto) {
    return this.history.books(user, id, { group, text, order: order ?? 'date', skip: skip ?? 0 });
  }

  @Put(':id/counts')
  @HttpCode(HttpStatus.NO_CONTENT)
  count(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number, @Body() { books, group, counts }: CountsDto) {
    return this.history.count(user, id, { books, group, counts });
  }

  @Post(':id/use')
  @HttpCode(HttpStatus.NO_CONTENT)
  use(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.history.use(user, id);
  }

  @Get(':id/outcome')
  outcome(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.history.outcome(user, id);
  }

  @Get(':id/unsure')
  async unsure(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return { books: await this.history.unsure(user, id) };
  }

  @Put(':id/books/:book/work')
  @HttpCode(HttpStatus.NO_CONTENT)
  settle(
    @CurrentUser() user: RequestUser,
    @Param('id', ParseIntPipe) id: number,
    @Param('book', ParseIntPipe) book: number,
    @Body() { key }: SettleDto,
  ) {
    return this.history.settle(user, id, book, key ?? null);
  }

  @Delete(':id')
  @HttpCode(HttpStatus.NO_CONTENT)
  remove(@CurrentUser() user: RequestUser, @Param('id', ParseIntPipe) id: number) {
    return this.history.remove(user, id);
  }
}
