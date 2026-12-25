import { fakeAsk, wanted } from '../../../../test/bookduet/fake-ask';
import type { InfoSource } from '../info-source';
import { SOURCES } from '.';

// What every source must keep to. A new one is tested by being in the list.
const sources = SOURCES.map((Source) => new Source({}));

describe('Every source', () => {
  it('has a name of its own, and an id that can be part of an address', () => {
    expect(new Set(sources.map((source) => source.id)).size).toBe(sources.length);
    for (const { id } of sources) expect(id).toMatch(/^[a-z][a-z-]+$/);
  });

  it.each(sources)('$id says what the site allows, how often it is asked and what it can do', (source: InfoSource) => {
    expect(source.about.length).toBeGreaterThan(20);
    expect([source.find, source.lists, source.offers].filter(Boolean).length).toBeGreaterThan(0);
    // Whatever asks a site has a pace, and goes easy where it isn't welcome.
    if (source.find || source.lists) expect(source.pace.everyMs).toBeGreaterThanOrEqual(source.askFirst ? 5000 : 500);
    if (source.askFirst) expect(source.pace.perDay).toBeLessThanOrEqual(500);
    const said = /at most ([\d,]+) a day/i.exec(source.about)?.[1];
    if (said) expect(source.pace.perDay).toBe(Number(said.replace(',', '')));
    if (source.kind === 'Shop') expect(source.offers).toBeDefined();
  });

  it.each(['goodreads', 'amazon', 'audible', 'livelib', 'yandexbooks'])('%s waits until the reader agrees', (id) => {
    expect(sources.find((source) => source.id === id)!.askFirst).toMatch(/server's address/);
  });

  it.each([
    ['GB', 'kobo', 'https://www.kobo.com/gb/en/search?query=Tower+John+Green'],
    ['DE', 'kobo', 'https://www.kobo.com/de/de/search?query=Tower+John+Green'],
    ['PL', 'kobo', 'https://www.kobo.com/pl/en/search?query=Tower+John+Green'],
    ['GB', 'librofm', 'https://libro.fm/search?q=Tower+John+Green'],
    ['GB', 'amazon-shop', 'https://www.amazon.co.uk/s?k=Tower+John+Green&i=digital-text'],
    ['RU', 'amazon-shop', 'https://www.amazon.com/s?k=Tower+John+Green&i=digital-text'],
    ['RU', 'litres-shop', 'https://www.litres.ru/search/?q=Tower+John+Green'],
  ])('in %s, %s is found at %s, without a request', async (country, id, address) => {
    const { ask, asked } = fakeAsk({}, { country });
    const [offer] = await sources.find((source) => source.id === id)!.offers!(wanted('Tower', 'John Green'), ask);
    expect(offer.address).toBe(address);
    expect(offer).not.toHaveProperty('price');
    expect(asked).toEqual([]);
  });
});
