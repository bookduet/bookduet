import { Inject, Injectable, NotFoundException } from '@nestjs/common';
import { and, desc, eq, getTableColumns, or, sql } from 'drizzle-orm';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { DB } from '../../db/db.module';
import { said } from '../advice/messages';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { places, works } from '../db/schema';
import { WorksService, type Asked } from '../works/works.service';
import type { DevicePlace, DevicePlaceDto, Finished, FinishedDto } from './places.dto';

/** A clock that is this far off is wrong. Less is the time a question takes on a slow network. */
const WRONG = 5 * 60_000;

type Row = Omit<typeof places.$inferInsert, 'userId' | 'workId'>;

/** Where a reader is in each book, on each device. */
@Injectable()
export class PlacesService {
  constructor(
    @Inject(DB) private readonly db: Db,
    private readonly works: WorksService,
  ) {}

  /** Keeps what the device [sent], and tells all there are, the last one first. [now] is what its clock says. */
  async ofBook(
    userId: number,
    book: Asked,
    now: number,
    sent: readonly DevicePlaceDto[],
    finished?: FinishedDto,
  ): Promise<{ places: DevicePlace[]; finished?: Finished }> {
    const [work] = await this.works.of([book]);
    if (!work) throw new NotFoundException('No book is called that');
    const off = now - Date.now();
    const ahead = Math.abs(off) > WRONG ? off : 0;
    // Nobody has read in the future.
    const here = (time: number) => Math.max(0, Math.min(Date.now(), time - ahead));
    const rows: Row[] = sent.map((place) => ({ ...place, seenAt: new Date(here(place.seenAt)) }));
    await this.keep(userId, work.id, finished ? [...rows, rowOf(finished, here)] : rows);
    const all = await this.of(userId, work.id);
    return said({
      places: all
        .filter(isPlace)
        .map(({ device, name, kind, fraction, at, page, chapter, seenAt }) =>
          said<DevicePlace>({ device, name, kind, fraction, at, page, chapter, seenAt: seenAt.getTime() + ahead }),
        ),
      finished: all.filter((row) => row.kind === 'finished').map((row) => finishedIn(row, ahead))[0],
    });
  }

  @SystemCron('0 4 * * *')
  everyDay(): Promise<void> {
    return forgetDeleted(this.db, places);
  }

  private async of(userId: number, workId: number) {
    const rows = await this.db
      .select(getTableColumns(places))
      .from(places)
      .innerJoin(works, eq(works.id, places.workId))
      // Those of a work that turned out to be this one are still under their own.
      .where(and(eq(places.userId, userId), or(eq(works.id, workId), eq(works.sameAs, workId))))
      .orderBy(desc(places.seenAt), places.device, places.kind);
    return onePerDevice(rows);
  }

  /** A place seen before the one that is there changes nothing. */
  private async keep(userId: number, workId: number, sent: readonly Row[]): Promise<void> {
    if (sent.length === 0) return;
    const rows = sent.map((row) => ({ ...row, userId, workId })).sort((a, b) => b.seenAt.getTime() - a.seenAt.getTime());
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

/** Of no device: what was said last counts, wherever that was. */
function rowOf({ at, saidAt }: FinishedDto, here: (time: number) => number): Row {
  const isFinished = typeof at === 'number';
  return {
    ...{ device: '', name: '', kind: 'finished', fraction: isFinished ? 1 : 0 },
    ...{ at: isFinished ? `${here(at)}` : null, seenAt: new Date(here(saidAt)) },
  };
}

const isPlace = <T extends { kind: string }>(row: T): row is T & { kind: DevicePlace['kind'] } => row.kind !== 'finished';

const finishedIn = ({ at, seenAt }: { at: string | null; seenAt: Date }, ahead: number): Finished =>
  said<Finished>({ at: at === null ? undefined : Number(at) + ahead, saidAt: seenAt.getTime() + ahead });

/** The first of each device and kind. */
function onePerDevice<T extends { device: string; kind: string }>(all: readonly T[]): T[] {
  const first = new Map<string, T>();
  for (const place of all) {
    const key = `${place.kind} ${place.device}`;
    if (!first.has(key)) first.set(key, place);
  }
  return [...first.values()];
}
