import { Inject, Injectable, NotFoundException } from '@nestjs/common';
import { and, desc, eq, getTableColumns, or, sql } from 'drizzle-orm';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { DB } from '../../db/db.module';
import { said } from '../advice/messages';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { places, works } from '../db/schema';
import { idOf } from '../works/work';
import { WorksService, type Asked } from '../works/works.service';
import type { DevicePlace, DevicePlaceDto } from './places.dto';

/** A clock that is this far off is wrong. Less is the time a question takes on a slow network. */
const WRONG = 5 * 60_000;

/** Where a reader is in each book, on each device. */
@Injectable()
export class PlacesService {
  constructor(
    @Inject(DB) private readonly db: Db,
    private readonly works: WorksService,
  ) {}

  /** The last one first. */
  async ofKey(userId: number, key: string): Promise<{ places: DevicePlace[] }> {
    return { places: await this.of(userId, await this.workWith(key)) };
  }

  async putKey(userId: number, key: string, sent: readonly DevicePlaceDto[]): Promise<{ places: DevicePlace[] }> {
    const work = await this.workWith(key);
    await this.keep(userId, work, sent, 0);
    return { places: await this.of(userId, work) };
  }

  /** For an app that knows the book by its name. [now] is what its clock says. */
  async ofBook(userId: number, book: Asked, now: number, sent: readonly DevicePlaceDto[]): Promise<{ places: DevicePlace[] }> {
    const [work] = await this.works.of([book]);
    if (!work) throw new NotFoundException('No book is called that');
    const off = now - Date.now();
    const ahead = Math.abs(off) > WRONG ? off : 0;
    await this.keep(userId, work.id, sent, ahead);
    return { places: (await this.of(userId, work.id)).map((place) => ({ ...place, seenAt: place.seenAt + ahead })) };
  }

  @SystemCron('0 4 * * *')
  everyDay(): Promise<void> {
    return forgetDeleted(this.db, places);
  }

  private async workWith(key: string): Promise<number> {
    const work = (await this.works.get([idOf(key) ?? 0])).values().next().value;
    if (!work) throw new NotFoundException('No book has this key');
    return work.id;
  }

  private async of(userId: number, workId: number): Promise<DevicePlace[]> {
    const rows = await this.db
      .select(getTableColumns(places))
      .from(places)
      .innerJoin(works, eq(works.id, places.workId))
      // Those of a work that turned out to be this one are still under their own.
      .where(and(eq(places.userId, userId), or(eq(works.id, workId), eq(works.sameAs, workId))))
      .orderBy(desc(places.seenAt), places.device, places.kind);
    return onePerDevice(rows).map(({ device, name, kind, fraction, at, page, chapter, seenAt }) =>
      said<DevicePlace>({ device, name, kind, fraction, at, page, chapter, seenAt: seenAt.getTime() }),
    );
  }

  /** A place seen before the one that is there changes nothing. [ahead] is how far the device's clock is. */
  private async keep(userId: number, workId: number, sent: readonly DevicePlaceDto[], ahead: number): Promise<void> {
    if (sent.length === 0) return;
    const now = Date.now();
    const rows = sent
      // Nobody has read in the future.
      .map((place) => ({ ...place, userId, workId, seenAt: new Date(Math.max(0, Math.min(now, place.seenAt - ahead))) }))
      .sort((a, b) => b.seenAt.getTime() - a.seenAt.getTime());
    const { name, fraction, at, page, chapter, seenAt } = getTableColumns(places);
    const set = Object.fromEntries(
      Object.entries({ name, fraction, at, page, chapter, seenAt }).map(([field, column]) => [field, sql`excluded.${sql.identifier(column.name)}`]),
    );
    await this.db
      .insert(places)
      .values(onePerDevice(rows))
      .onConflictDoUpdate({
        target: [places.userId, places.workId, places.device, places.kind],
        set,
        setWhere: sql`excluded.seen_at >= ${places.seenAt}`,
      });
  }
}

/** The first of each device and kind. */
function onePerDevice<T extends { device: string; kind: string }>(all: readonly T[]): T[] {
  const first = new Map<string, T>();
  for (const place of all) {
    const key = `${place.kind} ${place.device}`;
    if (!first.has(key)) first.set(key, place);
  }
  return [...first.values()];
}
