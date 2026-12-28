import { Body, Controller, Get, HttpCode, HttpStatus, Param, Post, Put, Query } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { KeyReadSafe } from '../../common/decorators/api-key-policy.decorator';
import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import {
  AuthorAskedDto,
  AuthorsAskedDto,
  BestAskedDto,
  BestsellersAskedDto,
  BookNameDto,
  BooksAskedDto,
  OffersAskedDto,
  ScoresAskedDto,
  SearchAskedDto,
  SeriesAskedDto,
  SitesAskedDto,
  SourceChangeDto,
} from './advice.dto';
import { AdviceService } from './advice.service';

/** What the app asks. Each question has its sample in docs/bookduet/api. */
@ApiTags('bookduet')
@Controller('bookduet')
export class AdviceController {
  constructor(private readonly advice: AdviceService) {}

  @Post('scores')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  scores(@CurrentUser() user: RequestUser, @Body() { books, look }: ScoresAskedDto) {
    return this.advice.scores(user.id, books, look ?? true);
  }

  @Post('sites')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  sites(@CurrentUser() user: RequestUser, @Body() { book, again }: SitesAskedDto) {
    return this.advice.sites(user.id, book, again ?? false);
  }

  @Post('score')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  score(@CurrentUser() user: RequestUser, @Body() book: BookNameDto) {
    return this.advice.score(user.id, book);
  }

  @Post('about')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  about(@CurrentUser() user: RequestUser, @Body() book: BookNameDto) {
    return this.advice.about(user.id, book);
  }

  @Get('search')
  search(@CurrentUser() user: RequestUser, @Query() { text, country, languages }: SearchAskedDto) {
    return this.advice.search(user.id, text, country, languages ?? []);
  }

  @Get('best')
  best(@CurrentUser() user: RequestUser, @Query() { genre, order, from, languages, atLeast, audio, skip }: BestAskedDto) {
    return this.advice.best(user.id, {
      genre,
      order: order ?? 'loved',
      from,
      languages: languages ?? [],
      atLeast: atLeast ?? 0,
      audio: audio === 'true',
      skip: skip ?? 0,
    });
  }

  @Get('authors')
  authors(@CurrentUser() user: RequestUser, @Query() { genre }: AuthorsAskedDto) {
    return this.advice.authors(user.id, genre);
  }

  @Get('author')
  author(@CurrentUser() user: RequestUser, @Query() { name }: AuthorAskedDto) {
    return this.advice.author(user.id, name);
  }

  @Get('series')
  series(@CurrentUser() user: RequestUser, @Query() { name, author }: SeriesAskedDto) {
    return this.advice.series(user.id, name, author);
  }

  @Get('bestsellers')
  bestsellers(@CurrentUser() user: RequestUser, @Query() { country }: BestsellersAskedDto) {
    return this.advice.bestsellers(user.id, country);
  }

  @Post('offers')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  offers(@CurrentUser() user: RequestUser, @Body() { book, country, shops }: OffersAskedDto) {
    return this.advice.offers(user.id, book, country, shops ?? []);
  }

  @Post('match')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  match(@CurrentUser() user: RequestUser, @Body() { books }: BooksAskedDto) {
    return this.advice.match(user.id, books);
  }

  @Get('sources')
  sources(@CurrentUser() user: RequestUser) {
    return this.advice.sources(user.id);
  }

  @Put('sources/:id')
  @HttpCode(HttpStatus.NO_CONTENT)
  change(@CurrentUser() user: RequestUser, @Param('id') id: string, @Body() change: SourceChangeDto) {
    return this.advice.change(user.id, id, change);
  }
}
