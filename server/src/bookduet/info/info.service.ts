import { Injectable, Logger } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { plainWords } from '../works/names';
import type { Work } from '../works/work';
import { WorksService } from '../works/works.service';
import { ChoicesService, type Change, type Used } from './choices.service';
import { SiteProblem, type Found, type FoundOffer, type InfoSource, type Search, type Wanted } from './info-source';
import { InfoSources } from './info-sources';
import { InfoRepository, type Fact, type FactNarration, type List } from './info.repository';
import { keyed, Sites } from './sites';

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
/** How long somebody waits for sites before getting what there is. The rest is there the next time. */
const PATIENCE = 6000;
const LISTS_KEEP = 12 * HOUR;
const SEARCH_KEEPS = 7 * DAY;
/** The most books waiting in the background. When more come, the oldest are left for the next time someone asks. */
const MOST_WAITING = 5000;
/** Each site has its own pace, so several books at a time keep them all busy. */
const AT_ONCE = 6;
/** So many entries of one book at one site are looked at. */
const MOST_ENTRIES = 3;

/** Asks the sites a reader uses, and remembers what they say. */
@Injectable()
export class InfoService {
  private readonly logger = new Logger(InfoService.name);
  private readonly running = new Map<string, Promise<void>>();
  private readonly failed = new Map<string, number>();
  private readonly waiting = new Map<number, Used[]>();
  private busy = 0;
  private filesCheckedAt = 0;

  constructor(
    private readonly sites: Sites,
    private readonly sources: InfoSources,
    private readonly choices: ChoicesService,
    private readonly repository: InfoRepository,
    private readonly works: WorksService,
  ) {}

  /** Every source as this reader has it. */
  async usedBy(userId: number, country?: string | null): Promise<Used[]> {
    this.readFiles();
    return this.choices.of(userId, country);
  }

  /** False when there is no such source. */
  async change(userId: number, id: string, change: Change): Promise<boolean> {
    if (!this.sources.find(id)) return false;
    await this.choices.change(userId, id, change);
    // One that was just turned on may need its file first.
    this.filesCheckedAt = 0;
    this.readFiles();
    return true;
  }

  async facts(works: readonly Work[], used: readonly Used[]): Promise<Map<number, Fact[]>> {
    const counted = new Set(used.filter(answers).map((each) => `${each.source.id}|${countryOf(each)}`));
    const facts = new Map<number, Fact[]>(works.map((work) => [work.id, []]));
    for (const fact of await this.repository.facts([...facts.keys()]))
      if (counted.has(`${fact.source}|${fact.country}`)) facts.get(fact.workId)!.push(fact);
    return facts;
  }

  async narrations(work: number, used: readonly Used[]): Promise<FactNarration[]> {
    const counted = new Set(used.filter(answers).map((each) => `${each.source.id}|${countryOf(each)}`));
    return (await this.repository.narrations(work)).filter((each) => counted.has(`${each.source}|${each.country}`));
  }

  /** For a book the reader has open: asks every site that is due, and waits a little for them. */
  async open(work: Work, used: readonly Used[]): Promise<void> {
    const known = await this.repository.facts([work.id]);
    const asking = used.filter((each) => due(each, known, true)).map((each) => this.look(work, each, { opened: true }));
    await patiently(asking);
  }

  /** For many books at once: asks the sites that allow it in the background, book by book. */
  async later(works: readonly Work[], used: readonly Used[]): Promise<void> {
    const allowed = used.filter((each) => !each.source.askFirst);
    const known = await this.repository.facts(works.map((work) => work.id));
    const facts = new Map(works.map((work): [number, Fact[]] => [work.id, []]));
    for (const fact of known) facts.get(fact.workId)?.push(fact);
    for (const work of works) {
      if (this.waiting.has(work.id) || !allowed.some((each) => due(each, facts.get(work.id) ?? [], false))) continue;
      const [oldest] = this.waiting.keys();
      if (this.waiting.size >= MOST_WAITING) this.waiting.delete(oldest);
      this.waiting.set(work.id, allowed);
    }
    while (this.busy < AT_ONCE && this.waiting.size > 0) void this.work();
  }

  /** Lets the sites search, once a week for the same words, and takes in what they find. False when some are still at it. */
  async search(search: Search, used: readonly Used[]): Promise<boolean> {
    const question = 'author' in search ? `author:${plainWords(search.author).join(' ')}` : `text:${plainWords(search.text).join(' ')}`;
    const asking = used
      .filter((each) => answers(each) && each.source.search && !each.source.askFirst)
      .map((each) =>
        this.once(`search|${each.source.id}|${question}`, each, async () => {
          if (Date.now() - (await this.repository.askedAt(each.source.id, question)) < SEARCH_KEEPS) return;
          await this.take(each, await each.source.search!(search, this.ask(each, { urgent: true })));
          await this.repository.setAsked(each.source.id, question);
        }),
      );
    return patiently(asking);
  }

  /** The books that readers of a site find alike to this one. */
  async alike(work: Work, used: readonly Used[]): Promise<Work[]> {
    const knowing = used.filter((each) => answers(each) && !!each.source.alike);
    if (knowing.length === 0) return [];
    if (!work.alike) {
      const asking = knowing.flatMap((each) => {
        const id = work.ids.find((one) => one.source === each.source.id)?.id;
        if (!id) return [];
        return this.once(`alike|${each.source.id}|${id}`, each, async () => {
          const works = await this.take(each, await each.source.alike!(id, this.ask(each, { urgent: true })));
          await this.works.setAlike(work.id, works);
        });
      });
      await patiently(asking);
    }
    const alike = work.alike ?? (await this.works.get([work.id])).get(work.id)?.alike ?? [];
    return (await this.works.inOrder(alike)).filter((other) => other.id !== work.id);
  }

  async lists(used: readonly Used[]): Promise<(List & { source: string })[]> {
    const all = await Promise.all(
      used
        .filter((each) => answers(each) && !!each.source.lists)
        .map(async (each) => {
          const there = await this.repository.lists(each.source.id, each.country);
          if (there.length > 0 && Date.now() - there[0].at.getTime() < LISTS_KEEP) return there;
          const reading = this.once(`lists|${each.source.id}|${each.country}`, each, async () => {
            const lists = await each.source.lists!(this.ask(each, { urgent: true }));
            const now: { id: string; name: string; works: number[] }[] = [];
            for (const { id, name, books } of lists) now.push({ id, name, works: await this.take(each, books) });
            await this.repository.setLists(each.source.id, each.country, now);
          });
          if (there.length > 0) return there;
          await patiently([reading]);
          return this.repository.lists(each.source.id, each.country);
        }),
    );
    return all.flat();
  }

  /** [shops] are the ones wanted, by their own id or their source's; all when there are none. */
  async offers(work: Work, used: readonly Used[], shops: readonly string[]): Promise<FoundOffer[]> {
    const wanted = (id: string) => shops.length === 0 || shops.includes(id);
    const all = await Promise.all(
      used
        .filter((each) => each.on && each.source.offers && sellsIn(each.source, each.country))
        .map(async (each) => {
          let offers: FoundOffer[] = [];
          const asking = this.quietly(each, 'offers', async () => {
            offers = await each.source.offers!(wantedOf(work, each.source)[0], this.ask(each, { urgent: true }));
          });
          await patiently([asking]);
          return offers.filter((offer) => wanted(each.source.id) || wanted(offer.shop));
        }),
    );
    return all.flat();
  }

  @SystemCron('0 4 * * *')
  async everyDay(): Promise<void> {
    await this.choices.forgetDeleted();
    await this.repository.forgetAsked(90);
  }

  /** Whether a site has said anything new about a book since. */
  private async look(work: Work, used: Used, how: { opened: boolean }): Promise<void> {
    const { source } = used;
    await this.once(`find|${source.id}|${countryOf(used)}|${work.id}`, used, async () => {
      let found: Found | null = null;
      // A site may have a book twice: what most people rated is the one meant.
      for (const wanted of wantedOf(work, source)) {
        const one = await source.find!(wanted, this.ask(used, { opened: how.opened, urgent: how.opened }));
        if (one && (!found || ratingsOf(one) > ratingsOf(found))) found = one;
      }
      const id = found ? await this.works.told(work.id, source.id, found) : work.id;
      await this.repository.tell(id, source.id, countryOf(used), found, how.opened ? 2 : 1);
    });
  }

  private async work(): Promise<void> {
    this.busy++;
    try {
      for (let next = this.waiting.entries().next(); !next.done; next = this.waiting.entries().next()) {
        const [id, used] = next.value;
        this.waiting.delete(id);
        const work = (await this.works.get([id])).get(id);
        if (!work) continue;
        const known = await this.repository.facts([work.id]);
        // One after the other: what the first site tells, such as an ISBN or another title, helps the next to find it.
        for (const each of used) if (due(each, known, false)) await this.look(work, each, { opened: false });
      }
    } catch (error) {
      // Not its message: one from the database has the titles in it.
      this.logger.warn(`[bookduet.background] [fail] errorClass=${classOf(error)} - stopped early`);
    } finally {
      this.busy--;
    }
  }

  private async take(used: Used, books: readonly Found[]): Promise<number[]> {
    const taken = new Map<number, Found>();
    for (const book of books) {
      const id = await this.works.take(used.source.id, book);
      const other = taken.get(id);
      if (other && ratingsOf(other) >= ratingsOf(book)) continue;
      taken.set(id, book);
      // A search or a list often names a book without its ratings; those are for `find`.
      if (book.ratings) await this.repository.tell(id, used.source.id, countryOf(used), book, 0);
    }
    return [...taken.keys()];
  }

  private ask(used: Used, how: { opened?: boolean; urgent?: boolean }) {
    return this.sites.ask(used.source, { country: used.country, token: used.token, ...how });
  }

  /** Runs the same question once at a time, and not again for a while after it failed. */
  private once(asked: string, used: Pick<Used, 'source' | 'token'>, run: () => Promise<void>): Promise<void> {
    const { source, token } = used;
    // What goes wrong with one reader's key says nothing about another's.
    const question = source.needsLogin ? `${asked}|${keyed(source, token)}` : asked;
    const already = this.running.get(question);
    if (already) return already;
    if (Date.now() < (this.failed.get(question) ?? 0) || !this.sites.open(source, token)) return Promise.resolve();
    const running = this.quietly(used, question.split('|')[0], run)
      .then((well) => {
        if (well) return;
        if (this.failed.size > MOST_WAITING) this.failed.clear();
        // A large file isn't fetched again and again.
        this.failed.set(question, Date.now() + (question.startsWith('file|') ? DAY : HOUR));
      })
      .finally(() => this.running.delete(question));
    this.running.set(question, running);
    return running;
  }

  /** Never throws: a silent site is no reason to stop. False when it failed. */
  private async quietly({ source, token }: Pick<Used, 'source' | 'token'>, what: string, run: () => Promise<void>): Promise<boolean> {
    const startedAt = Date.now();
    try {
      await run();
      return true;
    } catch (error) {
      if (error instanceof SiteProblem) this.sites.heed(source, token, error);
      // Neither the address nor the question: they say what someone reads.
      const why = error instanceof SiteProblem ? `${error.kind}: ${error.message}` : classOf(error);
      this.logger.warn(
        `[bookduet.info] [fail] source=${source.id} op=${what} durationMs=${Date.now() - startedAt} errorClass=${classOf(error)} error="${sanitizeLogValue(why)}" - no answer`,
      );
      return false;
    }
  }

  /** Reads the files that are due, for the sources somebody uses. Looks at most once an hour. */
  private readFiles(): void {
    if (Date.now() - this.filesCheckedAt < HOUR) return;
    this.filesCheckedAt = Date.now();
    for (const source of this.sources.all())
      if (source.file) void this.once(`file|${source.id}`, { source, token: null }, () => this.readFile(source, source.file!));
  }

  private async readFile(source: InfoSource, file: NonNullable<InfoSource['file']>): Promise<void> {
    if (source.askFirst && !(await this.choices.turnedOn()).has(source.id)) return;
    if (Date.now() - (await this.repository.askedAt(source.id, 'file')) < file.everyDays * DAY) return;
    const startedAt = Date.now();
    this.logger.log(`[bookduet.file] [start] source=${source.id} - reading the site's file`);
    const used: Used = { source, on: true, signedIn: false, country: '', token: null };
    let books = 0;
    for await (const some of file.read(this.ask(used, {}))) books += (await this.take(used, some)).length;
    await this.repository.setAsked(source.id, 'file');
    // Its books can be found from now on.
    for (const question of this.failed.keys()) if (question.startsWith(`find|${source.id}|`)) this.failed.delete(question);
    this.logger.log(`[bookduet.file] [end] source=${source.id} durationMs=${Date.now() - startedAt} books=${books} - file read`);
  }
}

/** Whether a source is on and has the key it needs. */
export function answers(used: Used): boolean {
  return used.on && (!used.source.needsLogin || used.signedIn);
}

export function countryOf(used: Used): string {
  return used.source.perCountry ? used.country : '';
}

function due(used: Used, known: readonly Fact[], opened: boolean): boolean {
  if (!answers(used) || !used.source.find) return false;
  const fact = known.find((each) => each.source === used.source.id && each.country === countryOf(used));
  return !fact || fact.depth < (opened && used.source.saysMoreOpened ? 2 : 1) || Date.now() - fact.at.getTime() > used.source.keepsDays * DAY;
}

const sellsIn = (source: InfoSource, country: string) => !source.countries || source.countries.includes(country);

const ratingsOf = (found: Found) => found.ratings ?? 0;

/** What to ask a site for: every entry it is known to have of this book, or the book by its names. */
function wantedOf(work: Work, source: InfoSource): [Wanted, ...Wanted[]] {
  const own = { title: work.title, author: work.author, language: work.language };
  const names = [own, ...work.names.filter((name) => name.title !== work.title)];
  const [first = null, ...others] = work.ids.filter((each) => each.source === source.id).map((each) => each.id);
  const wanted = (id: string | null): Wanted => ({ names, isbns: work.isbns, language: work.language, id });
  return [wanted(first), ...others.slice(0, MOST_ENTRIES - 1).map(wanted)];
}

/** Waits for all of them, but not longer than a reader would. False when some are not done. */
async function patiently(asking: readonly Promise<unknown>[]): Promise<boolean> {
  if (asking.length === 0) return true;
  let timer: NodeJS.Timeout | undefined;
  const enough = new Promise<false>((stop) => (timer = setTimeout(stop, PATIENCE, false)));
  const all = await Promise.race([Promise.all(asking).then(() => true), enough]);
  clearTimeout(timer);
  return all;
}

const classOf = (error: unknown) => (error instanceof Error ? error.name : 'UnknownError');
