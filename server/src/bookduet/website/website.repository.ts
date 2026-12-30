import { Inject, Injectable } from '@nestjs/common';
import { eq, sql } from 'drizzle-orm';

import type { WebsiteChoice as Choice } from '@bookorbit/types';
import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { websites } from '../db/schema';

type WebsiteChoice = Pick<Choice, 'showsRatings'>;

/** How each reader wants our pages. */
@Injectable()
export class WebsiteRepository {
  constructor(@Inject(DB) private readonly db: Db) {}

  async choice(userId: number): Promise<WebsiteChoice> {
    const [row] = await this.db.select().from(websites).where(eq(websites.userId, userId));
    return { showsRatings: row?.showsRatings ?? true };
  }

  async choose(userId: number, choice: WebsiteChoice): Promise<void> {
    await this.db
      .insert(websites)
      .values({ userId, ...choice })
      .onConflictDoUpdate({ target: websites.userId, set: choice });
  }

  async takesRequests(): Promise<boolean> {
    const { rows } = await this.db.execute<{ there: boolean }>(sql`select exists (select 1 from public.download_clients where enabled) there`);
    return rows[0]?.there === true;
  }

  /** Who was here lately: the website and the app get a new token all the time. */
  async readers(): Promise<number[]> {
    const { rows } = await this.db.execute<{ id: number }>(sql`
      select id from public.users u where active and exists
        (select 1 from public.refresh_tokens t where t.user_id = u.id and t.created_at > now() - interval '14 days')
      order by id`);
    return rows.map(({ id }) => id);
  }
}
