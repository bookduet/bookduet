import { Body, Controller, ForbiddenException, Get, HttpCode, HttpStatus, Param, ParseIntPipe, Post, Put, Query } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';

import { KeyReadSafe } from '../../common/decorators/api-key-policy.decorator';
import { CurrentUser } from '../../common/decorators/current-user.decorator';
import type { RequestUser } from '../../common/types/request-user';
import { AuthorAskedDto, BestsellersAskedDto, SourceChangeDto } from '../advice/advice.dto';
import { BestRatedAskedDto, LibraryScoresAskedDto, MarkDto, WebsiteChoiceDto } from './website.dto';
import { WebsiteService } from './website.service';

/** What our pages of the website ask. The types of the answers are in `discover.ts` in `packages/types`. */
@ApiTags('bookduet')
@Controller('bookduet/website')
export class WebsiteController {
  constructor(private readonly website: WebsiteService) {}

  @Get('bestsellers')
  bestsellers(@CurrentUser() user: RequestUser, @Query() { country }: BestsellersAskedDto) {
    return this.website.bestsellers(user, country);
  }

  @Get('best')
  best(@CurrentUser() user: RequestUser, @Query() asked: BestRatedAskedDto) {
    const { genre, order, languages, atLeast, audio, skip, above, mine, free } = asked;
    return this.website.best(user, {
      ...{ genre, order: order ?? 'loved', languages: languages ?? [], atLeast: atLeast ?? 0, audio: audio === 'true', skip: skip ?? 0 },
      ...{ above, mine: mine === 'true', free: free === 'true' },
    });
  }

  @Get('authors')
  authors(@CurrentUser() user: RequestUser, @Query() { genre, languages, mine }: BestRatedAskedDto) {
    return this.website.authors(user, genre, languages ?? [], mine === 'true');
  }

  @Get('author')
  author(@CurrentUser() user: RequestUser, @Query() { name }: AuthorAskedDto) {
    return this.website.author(user, name);
  }

  @Get('genres/:language')
  genres(@Param('language') language: string) {
    return this.website.genres(language);
  }

  @Get('books/:key')
  book(@CurrentUser() user: RequestUser, @Param('key') key: string) {
    return this.website.book(user, key);
  }

  @Get('books/:key/offers')
  offers(@CurrentUser() user: RequestUser, @Param('key') key: string, @Query() { country }: BestsellersAskedDto) {
    return this.website.offers(user, key, country);
  }

  @Put('books/:key/mark')
  @HttpCode(HttpStatus.NO_CONTENT)
  mark(@CurrentUser() user: RequestUser, @Param('key') key: string, @Body() { mark }: MarkDto) {
    return this.website.mark(user, key, mark);
  }

  @Post('scores')
  @HttpCode(HttpStatus.OK)
  @KeyReadSafe()
  scores(@CurrentUser() user: RequestUser, @Body() { bookIds }: LibraryScoresAskedDto) {
    return this.website.scores(user, bookIds);
  }

  @Get('ratings/:bookId')
  async ratings(@CurrentUser() user: RequestUser, @Param('bookId', ParseIntPipe) bookId: number) {
    return { ratings: await this.website.ofLibrary(user, bookId) };
  }

  @Get('choice')
  choice(@CurrentUser() user: RequestUser) {
    return this.website.choice(user.id);
  }

  @Put('choice')
  @HttpCode(HttpStatus.NO_CONTENT)
  choose(@CurrentUser() user: RequestUser, @Body() choice: WebsiteChoiceDto) {
    return this.website.choose(user.id, choice);
  }

  /** Where scores come from is one choice for all who made none, so only who runs the server sees it here. */
  @Get('sources')
  sources(@CurrentUser() user: RequestUser) {
    this.isAllowed(user);
    return this.website.sources(user);
  }

  @Put('sources/:id')
  @HttpCode(HttpStatus.NO_CONTENT)
  changeSource(@CurrentUser() user: RequestUser, @Param('id') id: string, @Body() change: SourceChangeDto) {
    this.isAllowed(user);
    return this.website.changeSource(user, id, change);
  }

  private isAllowed(user: RequestUser): void {
    if (!user.isSuperuser) throw new ForbiddenException('Only who runs the server can do this');
  }
}
