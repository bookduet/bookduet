import { Inject, Injectable, Logger, NotFoundException, UnprocessableEntityException } from '@nestjs/common';
import { sql } from 'drizzle-orm';

import type { WhyNotMade } from '@bookorbit/types';
import type { RequestUser } from '../../common/types/request-user';
import { DB } from '../../db/db.module';
import { BookService } from '../../modules/book/book.service';
import type { Db } from '../db/db';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { readApart } from './apart';
import type { TextChapter } from './chapters';
import { NoWords } from './no-words';
import { languageOf } from './sentences';

/** The one that the app would read comes first. */
const READABLE = ['epub', 'kepub', 'fb2', 'azw3', 'azw', 'mobi'];

export interface LibraryText {
  title: string;
  author: string;
  chapters: TextChapter[];
}

/** The text of the books in BookOrbit's libraries. */
@Injectable()
export class LibraryTexts {
  private readonly logger = new Logger(LibraryTexts.name);

  constructor(
    @Inject(DB) private readonly db: Db,
    private readonly books: BookService,
  ) {}

  /** Of a book that [user] may see. Says why when no voice can read it. */
  async of(bookId: number, user: RequestUser): Promise<LibraryText> {
    await this.books.verifyBookAccess(bookId, user);
    const book = await this.find(bookId);
    if (!book) throw new NotFoundException('There is no such book');
    const file = READABLE.flatMap((format) => book.files.filter((one) => one.format === format)).at(0);
    if (!file) throw refused('format');
    try {
      const { chapters } = await readApart(file.path, languageOf(book.language));
      return { title: book.title ?? '', author: book.author ?? '', chapters };
    } catch (error) {
      if (!(error instanceof NoWords)) throw error;
      const { why, cause, durationMs } = error;
      if (why === 'damaged') {
        const told = cause instanceof Error ? ` errorClass=${cause.name} error="${sanitizeLogValue(cause.message)}"` : '';
        this.logger.warn(`[bookduet.texts] [fail] bookId=${bookId} durationMs=${durationMs}${told} - its file can't be read`);
      }
      throw refused(why);
    }
  }

  private async find(bookId: number) {
    const { rows } = await this.db.execute<{
      title: string | null;
      language: string | null;
      author: string | null;
      files: { path: string; format: string | null }[];
    }>(sql`
      select m.title, m.language,
        (select string_agg(a.name, ', ' order by ba.display_order, ba.author_id)
          from public.book_authors ba join public.authors a on a.id = ba.author_id where ba.book_id = b.id) as author,
        (select coalesce(json_agg(json_build_object('path', f.absolute_path, 'format', f.format) order by f.sort_order, f.id), '[]')
          from public.book_files f where f.book_id = b.id) as files
      from public.books b join public.book_metadata m on m.book_id = b.id where b.id = ${bookId}`);
    return rows.at(0);
  }
}

const refused = (why: WhyNotMade) => new UnprocessableEntityException({ errorCode: why, message: 'No voice can read this book' });
