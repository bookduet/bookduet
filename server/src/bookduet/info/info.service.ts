import { Injectable, Logger } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { sanitizeLogValue } from '../../common/utils/log-sanitize.utils';
import { plainWords } from '../works/names';
import type { Work } from '../works/work';
import { WorksService } from '../works/works.service';
import { ChoicesService, type Change, type Used } from './choices.service';
import { SiteProblem, type Ask, type Found, type FoundOffer, type InfoSource, type Search, type Wanted } from './info-source';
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

/** What a site said of a book: nobody rated it there, it doesn't have it, it wasn't asked yet, or it can't be asked. */
export type Reply = 'Rated' | 'Unrated' | 'Missing' | 'NotYet' | 'Silent' | 'Off' | 'SignIn';

/** How looking a book up went: a site was asked, there was nothing to ask, a site broke down, or one has had enough for today. */
export type Ahead = 'asked' | 'known' | 'failed' | 'waits' | 'closed';

/** Asks the sites a reader uses, and remembers what they say. */
@Injectable()
export class InfoService {
  private readonly logger = new Logger(InfoService.name);
  private readonly running = new Map<string, Promise<void>>();
  private readonly failed = new Map<string, number>();
  private readonly waiting = new Map<number, Used[]>();
  private readonly working = new Set<number>();
  private busy = 0;
  private filesCheckedAt = 0;

  constructor(
    private readonly sites: Sites,
    private readonly sources: InfoSources,
    private readonly choices: ChoicesService,
    private readonly repository: InfoRepository,
    private readonly works: WorksService,
  ) {}

  /** Every source as this reader has it. A country is remembered as theirs, except when it isn't their home. */
  async usedBy(userId: number, country?: string | null, isHome = true): Promise<Used[]> {
    this.readFiles();
    return this.choices.of(userId, country, isHome);
  }

  /** The way to one site, at its pace, for a reader who waits. Null when there is no such site. */
  siteFor(id: string, used: readonly Used[]): Ask | null {
    const site = used.find(({ source }) => source.id === id);
    return site ? this.sites.ask(site.source, { country: site.country, token: site.token, urgent: true }) : null;
  }

  /** Only for who has none: the reader's app knows better than their browser. */
  settle(userId: number, country: string): Promise<void> {
    return this.choices.settle(userId, country);
  }

  homeOf(userId: number): Promise<string | null> {
    return this.choices.home(userId);
  }

  /** The sources as the owner of the server has them, for what is looked up for all. */
  usedByOwner(): Promise<Used[]> {
    return this.choices.ofOwner();
  }

  /** False when there is no such source. */
  async change(userId: number, id: string, change: Change): Promise<boolean> {
    if (!this.sources.find(id)) return false;
    await this.choices.change(userId, id, change);
    this.changed(change);
    return true;
  }

  /** As [change], for everybody who didn't choose themselves. */
  async changeForAll(id: string, change: Pick<Change, 'on' | 'lists'>): Promise<boolean> {
    if (!this.sources.find(id)) return false;
    await this.choices.changeForAll(id, change);
    this.changed(change);
    return true;
  }

  private changed(change: Change): void {
    // What waits is with the choices of when it was asked for. It is asked for again when someone sees the book.
    if (change.on === false || change.lists === false) this.waiting.clear();
    // One that was just turned on may need its file first.
    this.filesCheckedAt = 0;
    this.readFiles();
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

  /** For a book the reader has open: asks every site that is due, and waits a little for them. With [again] also those that had no rating. */
  async open(work: Work, used: readonly Used[], again = false): Promise<void> {
    const known = (await this.repository.facts([work.id])).filter((fact) => !again || fact.ratings > 0);
    if (again) for (const each of used) this.failed.delete(findOf(work, each));
    await patiently(used.filter((each) => due(each, known, true)).map((each) => this.look(work, each, true, again)));
  }

  /** What each site that rates books said of this one, whether or not it is asked. */
  async told(work: Work, used: readonly Used[]): Promise<{ source: InfoSource; reply: Reply; fact?: Fact }[]> {
    const facts = await this.repository.facts([work.id]);
    return used
      .filter(({ source }) => source.kind === 'Ratings' && !!source.find && !source.reactionsOnly)
      .map((each) => {
        const { source } = each;
        const fact = facts.find((one) => one.source === source.id && one.country === countryOf(each));
        if (!each.on) return { source, reply: 'Off' };
        if (!answers(each)) return { source, reply: 'SignIn' };
        if (fact)
          return { source, fact, reply: fact.ratings > 0 ? 'Rated' : work.ids.some((one) => one.source === source.id) ? 'Unrated' : 'Missing' };
        const silent = !this.sites.open(source, each.token) || this.hasFailed(work, each);
        return { source, reply: silent ? 'Silent' : 'NotYet' };
      });
  }

  /** For a book of the library nobody has looked at. */
  async ahead(work: Work, used: readonly Used[]): Promise<Ahead> {
    // What a site gives in a file is known already.
    const able = used.filter(({ source }) => source.kind === 'Ratings' && !source.askFirst && !source.needsLogin && !source.file);
    const known = await this.repository.facts([work.id]);
    const asking = able.filter((one) => due(one, known, false));
    let waits = false;
    for (const each of asking) {
      const isOpen = () => this.sites.open(each.source, each.token, false);
      if (!isOpen()) return 'closed';
      if (this.hasFailed(work, each)) {
        waits = true;
        continue;
      }
      await this.look(work, each, false);
      if (!isOpen()) return 'closed';
      if (this.hasFailed(work, each)) return 'failed';
    }
    if (waits) return 'waits';
    return asking.length > 0 ? 'asked' : 'known';
  }

  /** For many books at once: asks the sites that allow it in the background, book by book. Gives the ones it is still busy with. */
  async later(works: readonly Work[], used: readonly Used[]): Promise<Set<number>> {
    const allowed = used.filter((each) => each.lists);
    const known = await this.repository.facts(works.map((work) => work.id));
    const facts = new Map(works.map((work): [number, Fact[]] => [work.id, []]));
    for (const fact of known) facts.get(fact.workId)?.push(fact);
    for (const work of works) {
      const isDue = (each: Used) =>
        due(each, facts.get(work.id) ?? [], false) && this.sites.open(each.source, each.token, false) && !this.hasFailed(work, each);
      if (this.waiting.has(work.id) || this.working.has(work.id) || !allowed.some(isDue)) continue;
      const [oldest] = this.waiting.keys();
      if (this.waiting.size >= MOST_WAITING) this.waiting.delete(oldest);
      this.waiting.set(work.id, allowed);
    }
    while (this.busy < AT_ONCE && this.waiting.size > 0) void this.work();
    return new Set(works.map((work) => work.id).filter((id) => this.waiting.has(id) || this.working.has(id)));
  }

  /** The works that every site it may ask about books in lists has answered about. */
  async settled(works: readonly Work[], used: readonly Used[]): Promise<Set<number>> {
    const asked = used.filter((each) => each.lists && each.source.kind === 'Ratings' && !!each.source.find && answers(each));
    if (asked.length === 0) return new Set();
    const unsettled = new Set<number>();
    const facts = new Map(works.map((work): [number, Fact[]] => [work.id, []]));
    for (const fact of await this.repository.facts([...facts.keys()])) facts.get(fact.workId)?.push(fact);
    for (const [id, known] of facts) if (asked.some((each) => due(each, known, false))) unsettled.add(id);
    return new Set([...facts.keys()].filter((id) => !unsettled.has(id)));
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

  /** Whether that is all: a shop may be slow, or not answer. */
  async lists(used: readonly Used[]): Promise<{ lists: (List & { source: string })[]; isAll: boolean }> {
    let isAll = true;
    const all = await Promise.all(
      used
        .filter((each) => answers(each) && !!each.source.lists)
        .map(async (each) => {
          const there = await this.repository.lists(each.source.id, each.country);
          const question = `lists|${each.source.id}|${each.country}`;
          if (Date.now() - (await this.repository.askedAt(each.source.id, `lists:${each.country}`)) < LISTS_KEEP) return there;
          const reading = this.once(question, each, async () => {
            const lists = await each.source.lists!(this.ask(each, { urgent: true }));
            const now: { id: string; name: string; audio: boolean; works: number[] }[] = [];
            for (const { id, name, audio = false, books } of lists) now.push({ id, name, audio, works: await this.take(each, books) });
            // A country that had lists doesn't lose them for an empty answer.
            if (now.length > 0) await this.repository.setLists(each.source.id, each.country, now);
            await this.repository.setAsked(each.source.id, `lists:${each.country}`);
          });
          if (there.length > 0) return there;
          if (!(await patiently([reading])) || this.isSilent(question, each)) isAll = false;
          return this.repository.lists(each.source.id, each.country);
        }),
    );
    return { lists: all.flat(), isAll };
  }

  /** [shops] are the ones wanted, by their own id or their source's; all when there are none. */
  async offers(work: Work, used: readonly Used[], shops: readonly string[]): Promise<{ offers: FoundOffer[]; isAll: boolean }> {
    let isAll = true;
    const wanted = (id: string) => shops.length === 0 || shops.includes(id);
    const all = await Promise.all(
      used
        .filter((each) => each.on && each.source.offers && sellsIn(each.source, each.country))
        .map(async (each) => {
          let offers: FoundOffer[] = [];
          const asking = this.quietly(each, 'offers', async () => {
            offers = await each.source.offers!(wantedOf(work, each.source), this.ask(each, { urgent: true }));
          });
          const isInTime = await patiently([asking]);
          if (!isInTime || !(await asking)) isAll = false;
          return offers.filter((offer) => wanted(each.source.id) || wanted(offer.shop));
        }),
    );
    return { offers: all.flat(), isAll };
  }

  @SystemCron('0 4 * * *')
  async everyDay(): Promise<void> {
    await this.choices.forgetDeleted();
    await this.repository.forgetAsked(90);
  }

  /** Asks one site about a book, unless it answered somebody else in the meantime. */
  private async look(work: Work, used: Used, opened: boolean, again = false): Promise<void> {
    const { source } = used;
    // Another site may have shown it to be a work we had, which has the facts now.
    const now = async () => (await this.works.get([work.id])).get(work.id)?.id ?? work.id;
    const ask = async () => {
      const known = await this.repository.facts([await now()]);
      if (!again && !due(used, known, opened)) return;
      const found = await source.find!(wantedOf(work, source, known), this.ask(used, { opened, urgent: opened }));
      const id = found ? await this.works.told(work.id, source.id, found) : await now();
      await this.repository.tell(id, source.id, countryOf(used), found, opened ? 2 : 1);
    };
    await this.once(findOf(work, used), used, ask, opened);
  }

  /** So lately that it isn't asked again yet. */
  private hasFailed(work: Work, used: Used): boolean {
    return Date.now() < (this.failed.get(findOf(work, used)) ?? 0);
  }

  /** Whether a question got no answer, and isn't asked again yet. */
  private isSilent(asked: string, { source, token }: Used): boolean {
    return Date.now() < (this.failed.get(questionOf(asked, source, token)) ?? 0) || !this.sites.open(source, token);
  }

  private async work(): Promise<void> {
    this.busy++;
    try {
      for (let next = this.waiting.entries().next(); !next.done; next = this.waiting.entries().next()) {
        const [id, used] = next.value;
        this.waiting.delete(id);
        this.working.add(id);
        try {
          const work = (await this.works.get([id])).get(id);
          if (!work) continue;
          const known = await this.repository.facts([work.id]);
          // One after the other: what the first site tells, such as an ISBN or another title, helps the next to find it.
          for (const each of used) if (due(each, known, false)) await this.look(work, each, false);
        } finally {
          this.working.delete(id);
        }
      }
    } catch (error) {
      // Not its message: one from the database has the titles in it.
      this.logger.warn(`[bookduet.background] [fail] errorClass=${classOf(error)} - stopped early`);
    } finally {
      this.busy--;
    }
  }

  private async take(used: Used, books: readonly Found[]): Promise<number[]> {
    const ids: number[] = [];
    for (const book of books) {
      const id = await this.works.take(used.source.id, book);
      // A search or a list often names a book without its ratings; those are for `find`.
      if (book.ratings) await this.repository.tell(id, used.source.id, countryOf(used), book, 0);
      ids.push(id);
    }
    return [...new Set(ids)];
  }

  private ask(used: Used, how: { opened?: boolean; urgent?: boolean }) {
    return this.sites.ask(used.source, { country: used.country, token: used.token, ...how });
  }

  /** Runs the same question once at a time, and not again for a while after it failed. */
  private once(asked: string, used: Pick<Used, 'source' | 'token'>, run: () => Promise<void>, urgent = true): Promise<void> {
    const { source, token } = used;
    const question = questionOf(asked, source, token);
    const already = this.running.get(question);
    if (already) return already;
    if (Date.now() < (this.failed.get(question) ?? 0) || !this.sites.open(source, token, urgent)) return Promise.resolve();
    const running = this.quietly(used, question.split('|')[0], run)
      .then((well) => {
        // When lists have had their part of the day, someone who opens the book may still ask.
        if (well || (!urgent && this.sites.open(source, token) && !this.sites.open(source, token, false))) return;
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
    const used: Used = { source, on: true, lists: true, signedIn: false, country: '', token: null };
    let books = 0;
    for await (const some of file.read(this.ask(used, {}))) books += (await this.take(used, some)).length;
    await this.repository.setAsked(source.id, 'file');
    // Its books can be found from now on.
    for (const question of this.failed.keys()) if (question.startsWith(`find|${source.id}|`)) this.failed.delete(question);
    this.logger.log(`[bookduet.file] [end] source=${source.id} durationMs=${Date.now() - startedAt} books=${books} - file read`);
  }
}

/** What goes wrong with one reader's key says nothing about another's. */
const questionOf = (asked: string, source: InfoSource, token: string | null) =>
  source.needsLogin && !asked.startsWith('find|') ? `${asked}|${keyed(source, token)}` : asked;

/** Whether a source is on and has the key it needs. */
export function answers(used: Used): boolean {
  return used.on && (!used.source.needsLogin || used.signedIn);
}

export function countryOf(used: Used): string {
  return used.source.perCountry ? used.country : '';
}

/** The question about one book to one site. */
const findOf = (work: Work, used: Used) => {
  const question = `find|${used.source.id}|${countryOf(used)}|${work.id}`;
  return used.source.needsLogin ? `${question}|${keyed(used.source, used.token)}` : question;
};

function due(used: Used, known: readonly Fact[], opened: boolean): boolean {
  if (!answers(used) || !used.source.find) return false;
  const fact = known.find((each) => each.source === used.source.id && each.country === countryOf(used));
  return !fact || fact.depth < (opened && used.source.saysMoreOpened ? 2 : 1) || Date.now() - fact.at.getTime() > used.source.keepsDays * DAY;
}

const sellsIn = (source: InfoSource, country: string) => !source.countries || source.countries.includes(country);

/** A site may have a book several times: it is asked for the entry of which the ratings are [known]. */
function wantedOf(work: Work, source: InfoSource, known: readonly Fact[] = []): Wanted {
  const own = { title: work.title, author: work.author, language: work.language };
  const entry = known.find((each) => each.source === source.id)?.entry;
  return {
    names: [own, ...work.names.filter((name) => name.title !== work.title)],
    isbns: work.isbns,
    language: work.language,
    id: entry ?? work.ids.find((each) => each.source === source.id)?.id ?? null,
  };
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
