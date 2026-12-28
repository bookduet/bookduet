import { createHash } from 'node:crypto';
import { createGunzip } from 'node:zlib';
import { Readable } from 'node:stream';
import { createInterface } from 'node:readline';
import { Inject, Injectable } from '@nestjs/common';

import { readBoundedText } from '../../common/utils/bounded-response';
import { safeFetch } from '../../common/utils/safe-fetch';
import { SiteProblem, type Ask, type AskOptions, type InfoSource } from './info-source';

/** Fetches one address without following where it leads. Tests answer in its place. */
export type Web = (address: string, init: RequestInit) => Promise<Response>;
export const WEB = Symbol('WEB');
/** The connection goes to the very address that was checked, so a name can't lead to a private one in between. */
export const web: Web = (address, init) => safeFetch(address, init, { pinResolvedAddress: true });

const TIME_LIMIT = 15_000;
const FILE_TIME_LIMIT = 30 * 60_000;
const MOST_BYTES = 4 * 1024 * 1024;
const MOST_HOPS = 4;
const HOUR = 3_600_000;
const DAY = 24 * HOUR;
/** Of what a site allows in a day, this much is for lists. The rest is kept for books somebody opens. */
const FOR_LISTS = 0.8;
// Sites see who asks. A source never says it is a browser.
const HEADERS = { 'user-agent': 'BookDuet/1 (+https://github.com/bookduet/bookduet)', 'accept-language': 'en;q=0.9, ru;q=0.8' };

export interface Asker {
  country: string;
  token: string | null;
  opened?: boolean;
  /** Someone is waiting for it: goes before what is looked up in the background. */
  urgent?: boolean;
}

/** The one way out to the sites: at each one's pace, with time limits, and never to an address inside the network. */
@Injectable()
export class Sites {
  private readonly queues = new Map<string, Queue>();
  private readonly refusedKeys = new Map<string, number>();

  constructor(@Inject(WEB) private readonly web: Web) {}

  ask(source: InfoSource, asker: Asker): Ask {
    const queue = this.queueOf(source);
    const fetched = async (address: string, options: AskOptions, limit: number) => {
      if (!this.open(source, asker.token, !!asker.urgent)) throw resting();
      await queue.turn(!!asker.urgent);
      try {
        return await this.fetch(address, options, limit);
      } catch (error) {
        const problem = error instanceof SiteProblem ? error : new SiteProblem('broken', error instanceof Error ? error.name : 'Error');
        this.heed(source, asker.token, problem);
        throw problem;
      }
    };
    const text = async (address: string, options: AskOptions = {}) => {
      const response = await fetched(address, options, TIME_LIMIT);
      return response && readBoundedText(response, MOST_BYTES);
    };
    return {
      country: asker.country,
      token: asker.token,
      opened: !!asker.opened,
      text,
      json: async <T>(address: string, options?: AskOptions) => {
        const body = await text(address, { ...options, headers: { accept: 'application/json', ...options?.headers } });
        if (body === null) return null;
        try {
          return JSON.parse(body) as T;
        } catch {
          throw new SiteProblem('broken', 'the answer is not JSON');
        }
      },
      lines: (address) => this.lines(() => fetched(address, {}, FILE_TIME_LIMIT)),
    };
  }

  /** Whether the site may be asked now, with this key. For one that isn't [urgent] it closes earlier in the day. */
  open(source: InfoSource, token: string | null = null, urgent = true): boolean {
    return this.queueOf(source).open(urgent) && Date.now() >= (this.refusedKeys.get(keyed(source, token)) ?? 0);
  }

  /** Stays away for as long as this answer asks for. */
  heed(source: InfoSource, token: string | null, problem: SiteProblem): void {
    if (problem.kind === 'busy') this.queueOf(source).pause(problem.waitMs ?? HOUR / 4);
    if (problem.kind !== 'refused') return;
    // What refuses once refuses again: a day of rest, not a way around it. A refused key is one reader's affair.
    if (token) this.refusedKeys.set(keyed(source, token), Date.now() + DAY);
    else this.queueOf(source).pause(DAY);
  }

  private async *lines(open: () => Promise<Response | null>): AsyncIterable<string> {
    const response = await open();
    if (!response?.body) return;
    const body = Readable.fromWeb(response.body as never);
    const packed = /gzip/.test(response.headers.get('content-type') ?? '') || new URL(response.url || 'file:///').pathname.endsWith('.gz');
    const plain = packed ? body.pipe(createGunzip()) : body;
    // An error in the first pipe doesn't reach the second by itself.
    body.on('error', (error) => plain.destroy(error));
    yield* createInterface({ input: plain, crlfDelay: Infinity });
  }

  private async fetch(address: string, options: AskOptions, limit: number): Promise<Response | null> {
    const signal = AbortSignal.timeout(limit);
    let init: RequestInit = {
      signal,
      headers: { ...HEADERS, ...(options.body === undefined ? {} : { 'content-type': 'application/json' }), ...options.headers },
      ...(options.body === undefined ? {} : { method: 'POST', body: JSON.stringify(options.body) }),
    };
    let next = new URL(address);
    for (let hop = 0; hop < MOST_HOPS; hop++) {
      const response = await this.web(next.href, init);
      const to = response.status >= 300 && response.status < 400 ? response.headers.get('location') : null;
      if (!to) return answered(response, next);
      void response.body?.cancel().catch(() => undefined);
      const target = new URL(to, next);
      // A key is for the site it belongs to.
      if (target.origin !== next.origin) init = { signal, headers: HEADERS };
      next = target;
    }
    throw new SiteProblem('broken', 'too many redirects');
  }

  private queueOf(source: InfoSource): Queue {
    const queue = this.queues.get(source.id) ?? new Queue(source.pace.everyMs, source.pace.perDay ?? Infinity);
    this.queues.set(source.id, queue);
    return queue;
  }
}

function answered(response: Response, from: URL): Response | null {
  // A pinned fetch and a test may leave the address out, and the end of it tells whether the file is packed.
  if (!response.url) Object.defineProperty(response, 'url', { value: from.href });
  if (response.ok && response.status !== 202) return response;
  void response.body?.cancel().catch(() => undefined);
  if (response.status === 404 || response.status === 410) return null;
  const wait = Number(response.headers.get('retry-after')) * 1000 || undefined;
  if (response.status === 429 || response.status === 503) throw new SiteProblem('busy', `status ${response.status}`, wait && Math.min(wait, DAY));
  // 202 is how some sites send a puzzle for browsers instead of the page.
  if ([202, 401, 403, 451].includes(response.status)) throw new SiteProblem('refused', `status ${response.status}`);
  throw new SiteProblem('broken', `status ${response.status}`);
}

/** Lets requests to one site through one by one. Those someone waits for go first. */
class Queue {
  private readonly urgent: Turn[] = [];
  private readonly patient: Turn[] = [];
  private free = 0;
  private closedUntil = 0;
  private today = { day: 0, asked: 0 };
  private timer: NodeJS.Timeout | null = null;

  constructor(
    private readonly everyMs: number,
    private readonly perDay: number,
  ) {}

  open(urgent: boolean): boolean {
    return Date.now() >= this.closedUntil && (this.today.day !== day() || this.today.asked < this.perDay * (urgent ? 1 : FOR_LISTS));
  }

  turn(urgent: boolean): Promise<void> {
    if (!this.open(urgent)) return Promise.reject(resting());
    return new Promise((go, no) => {
      (urgent ? this.urgent : this.patient).push({ go, no });
      this.next();
    });
  }

  pause(ms: number): void {
    this.closedUntil = Math.max(this.closedUntil, Date.now() + ms);
    for (const { no } of [...this.urgent.splice(0), ...this.patient.splice(0)]) no(resting());
  }

  private next(): void {
    if (this.timer || this.urgent.length + this.patient.length === 0) return;
    this.timer = setTimeout(
      () => {
        this.timer = null;
        const urgent = this.urgent.length > 0;
        const turn = this.urgent.shift() ?? this.patient.shift();
        if (turn && !this.open(urgent)) turn.no(resting());
        else if (turn) {
          this.free = Date.now() + this.everyMs;
          this.count();
          turn.go();
        }
        this.next();
      },
      Math.max(0, this.free - Date.now()),
    );
    this.timer.unref();
  }

  private count(): void {
    if (this.today.day !== day()) this.today = { day: day(), asked: 0 };
    this.today.asked++;
  }
}

interface Turn {
  go: () => void;
  no: (why: SiteProblem) => void;
}

/** The source, and which reader's key: its hash, so that no key stays about. */
export const keyed = (source: InfoSource, token: string | null) =>
  token ? `${source.id}|${createHash('sha256').update(token).digest('hex')}` : source.id;
const day = () => Math.floor(Date.now() / DAY);
const resting = () => new SiteProblem('later', 'the site is given a rest');
