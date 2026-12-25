import { BadRequestException, Inject, Injectable, NotFoundException } from '@nestjs/common';
import { and, eq, sql } from 'drizzle-orm';
import { Open } from 'unzipper';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { copies } from '../db/schema';

/** Of a whole request. A copy of 10,000 books with notes is a few megabytes, and a third more in Base64. */
export const MOST_BYTES = 32 * 1024 * 1024;
/** Why a copy could have so little in it for so long: the reader threw things away. */
const BELIEVED_AFTER = 90 * 24 * 3_600_000;

/** One copy for each reader of what their app holds, and an older one, so that an empty copy does no harm. */
@Injectable()
export class BackupService {
  constructor(@Inject(DB) private readonly db: Db) {}

  async put(userId: number, madeAt: number, agreed: boolean, base64: string): Promise<void> {
    const body = Buffer.from(base64, 'base64');
    // What isn't Base64 is left out without a word.
    const holds = body.length === Buffer.byteLength(base64, 'base64') ? await heldIn(body) : null;
    if (holds === null) throw new BadRequestException('This is not a whole copy');
    const copy = { madeAt, agreed, holds, body, keptAt: new Date() };
    await this.db.transaction(async (tx) => {
      // One at a time for each reader, as two phones may send theirs in the same night.
      await tx.execute(sql`select pg_advisory_xact_lock(hashtext('bookduet.copies'), ${userId})`);
      const [last, older] = await this.both(userId, tx);
      if (last && !isDoubted(last, older)) {
        await tx.delete(copies).where(and(eq(copies.userId, userId), copies.older));
        await tx.update(copies).set({ older: true, keptAt: copy.keptAt }).where(eq(copies.userId, userId));
      }
      await tx
        .insert(copies)
        .values({ userId, older: false, ...copy })
        .onConflictDoUpdate({ target: [copies.userId, copies.older], set: copy });
    });
  }

  async get(userId: number): Promise<{ at: number; body: string }> {
    const [last, older] = await this.both(userId);
    const [copy] = await this.db
      .select()
      .from(copies)
      .where(and(eq(copies.userId, userId), eq(copies.older, !!last && isDoubted(last, older))));
    if (!copy) throw new NotFoundException('There is no copy yet');
    return { at: copy.madeAt, body: copy.body.toString('base64') };
  }

  @SystemCron('0 4 * * *')
  everyDay(): Promise<void> {
    return forgetDeleted(this.db, copies);
  }

  /** The last and the older one, without what is in them. */
  private async both(userId: number, db: Pick<Db, 'select'> = this.db): Promise<(Held | undefined)[]> {
    const { older, holds, keptAt, agreed } = copies;
    const rows = await db.select({ older, holds, keptAt, agreed }).from(copies).where(eq(copies.userId, userId));
    return [rows.find((row) => !row.older), rows.find((row) => row.older)];
  }
}

interface Held {
  holds: number;
  keptAt: Date;
  agreed: boolean;
}

/** Whether most of what there was is gone, as when an app was set up anew, and nothing says yet that it should be. */
const isDoubted = (last: Held, older: Held | undefined) =>
  !!older && !last.agreed && last.holds < older.holds / 2 && last.keptAt.getTime() - older.keptAt.getTime() < BELIEVED_AFTER;

/** How much a zip has in it. Null when it isn't one, or its end is missing. */
async function heldIn(zip: Buffer): Promise<number | null> {
  try {
    const { files } = await Open.buffer(zip);
    return files.reduce((sum, file) => sum + file.uncompressedSize, 0);
  } catch {
    return null;
  }
}
