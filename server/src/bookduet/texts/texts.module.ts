import { Module } from '@nestjs/common';

import { BookModule } from '../../modules/book/book.module';
import { LibraryTexts } from './library-texts.service';

@Module({ imports: [BookModule], providers: [LibraryTexts], exports: [LibraryTexts] })
export class TextsModule {}
