import { Inject, Injectable, Logger } from '@nestjs/common';
import type { ConfigType } from '@nestjs/config';

import { stressesConfig } from './stresses.config';
import { type Doubt, ruled } from './words';

/** The first question after a rest may wait until the model is loaded. */
const ANSWER_MS = 60_000;
/** So long nobody asks again after it didn't answer. */
const REST_MS = 60_000;

const SHORT = 'Ответь одной цифрой: 1 или 2.';
const LONG =
  'Сначала одной короткой фразой разбери слово в этом предложении: с каким словом оно связано, на какой вопрос отвечает, ' +
  'один предмет или несколько. Последней строкой напиши только цифру: 1 или 2.';

/** Nobody can be asked now. */
export class Silent extends Error {}

/** A language model that chooses between two meanings of a word. About stresses themselves it knows nothing. */
@Injectable()
export class Judge {
  private readonly logger = new Logger(Judge.name);
  private silentUntil = 0;
  /** One question at a time: the model may have others to answer. */
  private turn: Promise<unknown> = Promise.resolve();

  constructor(@Inject(stressesConfig.KEY) private readonly config: ConfigType<typeof stressesConfig>) {}

  get isSetUp(): boolean {
    return !!this.config.judgeUrl;
  }

  /** How the word is said in [sentence], or null when that isn't sure. Throws [Silent] when it can't be asked. */
  async settle(sentence: string, doubt: Doubt): Promise<string | null> {
    return (
      ruled(sentence, doubt) ??
      (await this.asked(sentence, doubt, SHORT, 4)) ??
      // Slower, and right about most of what is left.
      (await this.asked(sentence, doubt, LONG, 150))
    );
  }

  /** Asks twice, the second time with the meanings the other way round: a model that isn't sure likes one place better. */
  private async asked(sentence: string, { at, word, readings }: Doubt, how: string, most: number): Promise<string | null> {
    const isThere = new RegExp(String.raw`(?<![\p{L}\p{N}])${word}(?![\p{L}\p{N}])`, 'giu');
    const isOften = (sentence.match(isThere)?.length ?? 0) > 1;
    const shown = isOften ? `[${word}]` : word;
    const text = isOften ? sentence.slice(0, at) + shown + sentence.slice(at + word.length) : sentence;
    const question = (one: string, other: string) =>
      `Предложение из книги: «${text}»\nЧто значит здесь слово «${shown.toLowerCase()}»?\n1) ${one}\n2) ${other}\n${how}`;
    const [one, other] = readings;
    const first = chosen(await this.answer(question(one.means, other.means), most));
    const second = chosen(await this.answer(question(other.means, one.means), most));
    if (first === '1' && second === '2') return one.said;
    return first === '2' && second === '1' ? other.said : null;
  }

  private answer(question: string, most: number): Promise<string> {
    const answer = this.turn.then(() => this.call(question, most));
    this.turn = answer.catch(() => undefined);
    return answer;
  }

  private async call(content: string, most: number): Promise<string> {
    if (Date.now() < this.silentUntil) throw new Silent();
    try {
      const response = await fetch(`${this.config.judgeUrl}/v1/chat/completions`, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          model: this.config.judgeModel,
          messages: [{ role: 'user', content }],
          temperature: 0,
          max_tokens: most,
          reasoning_effort: 'none',
          priority: this.config.judgePriority,
        }),
        signal: AbortSignal.timeout(ANSWER_MS),
      });
      if (!response.ok) throw new Error(`It answered ${response.status}`);
      const { choices } = (await response.json()) as { choices: { message: { content: string | null } }[] };
      const answer = choices[0].message.content?.trim();
      // One that thinks before it answers, though it was asked not to, never gets to the answer.
      if (!answer) throw new Error('It answered nothing');
      return answer;
    } catch (error) {
      this.silentUntil = Date.now() + REST_MS;
      // Not every message: it may have a piece of the answer in it.
      const { name, message, cause } = error as Error & { cause?: { code?: string } };
      const why = message.startsWith('It answered ') ? message : (cause?.code ?? 'no answer');
      this.logger.warn(`[bookduet.stresses] [wait] errorClass=${name} - ${why}: the voice settles the stresses itself for now`);
      throw new Silent();
    }
  }
}

/** The number in the last line: before it stands what it thought. */
const chosen = (answer: string): string | undefined => answer.split('\n').at(-1)?.match(/[12]/g)?.at(-1);
