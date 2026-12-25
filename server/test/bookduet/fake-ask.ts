import type { Ask, AskOptions, Wanted } from '../../src/bookduet/info/info-source';

/** Answers a source in place of its site: by the first of [answers] whose name is part of the address. */
export function fakeAsk(answers: Record<string, unknown>, how: Partial<Pick<Ask, 'country' | 'token' | 'opened'>> = {}) {
  const asked: { address: string; options?: AskOptions }[] = [];
  const answer = (address: string, options?: AskOptions) => {
    asked.push({ address, options });
    const known = Object.entries(answers).find(([part]) => decodeURIComponent(address.replaceAll('+', ' ')).includes(part));
    if (!known) throw new Error(`Nothing prepared for ${address}`);
    if (known[1] instanceof Error) throw known[1];
    return known[1];
  };
  const ask: Ask = {
    country: 'GB',
    token: null,
    opened: false,
    ...how,
    text: async (address, options) => Promise.resolve(answer(address, options) as string | null),
    json: async <T>(address: string, options?: AskOptions) => Promise.resolve(answer(address, options) as T | null),
    // eslint-disable-next-line @typescript-eslint/require-await
    lines: async function* (address) {
      yield* answer(address) as string[];
    },
  };
  return { ask, asked };
}

export const wanted = (title: string, author: string, more: Partial<Wanted> = {}): Wanted => ({
  names: [{ title, author }],
  isbns: [],
  language: null,
  id: null,
  ...more,
});
