import { BadRequestException, Inject, Injectable, Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { eq, inArray, sql } from 'drizzle-orm';

import { decryptAesGcm, encryptAesGcm, parseAesGcmKey } from '../../common/secrets/aes-gcm-secret';
import { DB } from '../../db/db.module';
import type { Db } from '../db/db';
import { forgetDeleted } from '../db/forget';
import { choices, readers } from '../db/schema';
import type { InfoSource } from './info-source';
import { InfoSources } from './info-sources';

/** Until a reader's app or browser says where it is. */
const DEFAULT_COUNTRY = 'GB';

/** A source as one reader has it. */
export interface Used {
  source: InfoSource;
  on: boolean;
  /** May be asked about books in lists, not only about one that is open. */
  lists: boolean;
  signedIn: boolean;
  /** The reader's own, or the one chosen for this source. */
  country: string;
  token: string | null;
}

export interface Change {
  on?: boolean | null;
  lists?: boolean | null;
  /** Empty for the reader's own again. */
  country?: string | null;
  /** Empty to sign out. */
  token?: string | null;
}

/** What each reader turned on, and their keys, encrypted as BookOrbit keeps its own. What they didn't choose is as the owner of the server has it. */
@Injectable()
export class ChoicesService {
  private readonly logger = new Logger(ChoicesService.name);
  private readonly key: Buffer | null;

  constructor(
    @Inject(DB) private readonly db: Db,
    private readonly sources: InfoSources,
    config: ConfigService,
  ) {
    this.key = parseAesGcmKey(config.get<string>('bookRequest.encryptionKey'));
  }

  /**
   * Every source there is, for this reader. A country that comes with the question is remembered for those that come
   * without, unless it is only looked at and not the reader's home.
   */
  async of(userId: number, asked?: string | null, isHome = true): Promise<Used[]> {
    const [owner, home] = await Promise.all([this.owner(), asked && !isHome ? asked.toUpperCase() : this.country(userId, asked)]);
    const rows = await this.db
      .select()
      .from(choices)
      .where(inArray(choices.userId, [userId, owner]));
    const of = (who: number) => new Map(rows.filter((row) => row.userId === who).map((row) => [row.source, row]));
    const [chosen, usual] = [of(userId), of(owner)];
    return this.sources.all().map((source) => {
      const choice = chosen.get(source.id);
      // Only whether a site is asked: a key and a country are each reader's own.
      const isOn = choice?.on ?? usual.get(source.id)?.on ?? null;
      const token = choice?.token ? this.decrypt(choice.token, source.id) : null;
      return {
        source,
        on: isOn ?? !source.askFirst,
        lists: !source.askFirst || !!(choice?.lists ?? usual.get(source.id)?.lists),
        signedIn: token !== null,
        country: choice?.country ?? home,
        token,
      };
    });
  }

  async ofOwner(): Promise<Used[]> {
    return this.of(await this.owner());
  }

  /** For everybody who didn't choose themselves. */
  async changeForAll(source: string, change: Pick<Change, 'on' | 'lists'>): Promise<void> {
    await this.change(await this.owner(), source, change);
  }

  async change(userId: number, source: string, change: Change): Promise<void> {
    const set = {
      ...(change.on === undefined || change.on === null ? {} : { on: change.on }),
      ...(change.lists === undefined || change.lists === null ? {} : { lists: change.lists }),
      ...(change.country === undefined || change.country === null ? {} : { country: change.country.toUpperCase() || null }),
      ...(change.token === undefined || change.token === null ? {} : { token: change.token.trim() ? this.encrypt(change.token.trim()) : null }),
    };
    if (Object.keys(set).length === 0) return;
    await this.db
      .insert(choices)
      .values({ userId, source, ...set })
      .onConflictDoUpdate({ target: [choices.userId, choices.source], set });
  }

  /** The sources somebody turned on. */
  async turnedOn(): Promise<Set<string>> {
    const rows = await this.db.selectDistinct({ source: choices.source }).from(choices).where(eq(choices.on, true));
    return new Set(rows.map((row) => row.source));
  }

  forgetDeleted(): Promise<void> {
    return forgetDeleted(this.db, choices, readers);
  }

  /** For a reader without a home yet. */
  async settle(userId: number, country: string): Promise<void> {
    await this.db.insert(readers).values({ userId, country: country.toUpperCase() }).onConflictDoNothing();
  }

  /** Where the reader's app said it is, or else their browser. */
  async home(userId: number): Promise<string | null> {
    const [row] = await this.db.select().from(readers).where(eq(readers.userId, userId));
    return row?.country ?? null;
  }

  /** Of several administrators the first. 0 on a server without any. */
  private async owner(): Promise<number> {
    const { rows } = await this.db.execute<{ id: number }>(sql`select id from public.users where is_superuser and active order by id limit 1`);
    return rows.at(0)?.id ?? 0;
  }

  private async country(userId: number, asked?: string | null): Promise<string> {
    if (!asked) return (await this.home(userId)) ?? DEFAULT_COUNTRY;
    const country = asked.toUpperCase();
    await this.db
      .insert(readers)
      .values({ userId, country })
      .onConflictDoUpdate({ target: readers.userId, set: { country }, setWhere: sql`${readers.country} <> ${country}` });
    return country;
  }

  private encrypt(token: string): string {
    if (this.key) return encryptAesGcm(this.key, token);
    throw new BadRequestException({
      message: 'Set BOOK_REQUEST_ENCRYPTION_KEY on the server before saving a key. Generate one with: openssl rand -hex 32',
      errorCode: 'REQUEST_ENCRYPTION_KEY_MISSING',
    });
  }

  private decrypt(token: string, source: string): string | null {
    try {
      if (this.key) return decryptAesGcm(this.key, token);
    } catch {
      // Written with another key: the reader has to sign in again.
    }
    this.logger.warn(`[bookduet.key] [fail] source=${source} errorClass=DecryptError - a reader's key can't be read`);
    return null;
  }
}
