import type { ProviderRegistry } from '../../modules/metadata-fetch/provider-registry';
import { wanted } from '../../../test/bookduet/fake-ask';
import type { Ask, InfoSource } from './info-source';
import { InfoSources } from './info-sources';

const ours = { id: 'ours', name: 'Ours' } as InfoSource;
const answer = {
  provider: 'club',
  providerId: '9',
  title: 'The Fifth Kingdom',
  authors: ['John Green'],
  communityRating: 4.4,
  communityRatingCount: 12,
};
const outside = (key: string, search: () => Promise<unknown>) => ({ key, label: `The ${key}`, source: 'external', search });
const registry = (...providers: object[]) => ({ all: () => providers }) as unknown as ProviderRegistry;
const book = wanted('The Fifth Kingdom', 'John Green');

describe("Outside services in BookOrbit's way", () => {
  it("join ours, but never take one's place, and BookOrbit's own sites stay out", () => {
    const sources = new InfoSources(
      [ours],
      registry(
        outside('club', () => Promise.resolve([])),
        outside('ours', () => Promise.resolve([])),
        { key: 'google', label: 'Google', source: 'builtin' },
      ),
    );
    expect(sources.all().map(({ id, name }) => [id, name])).toEqual([
      ['ours', 'Ours'],
      ['club', 'The club'],
    ]);
    expect(sources.find('google')).toBeUndefined();
  });

  it('give their rating for the same book only', async () => {
    const [club] = new InfoSources([], registry(outside('club', () => Promise.resolve([{ ...answer, title: 'Towers' }, answer])))).all();
    expect(await club.find!(book, {} as Ask)).toMatchObject({ id: '9', value: 4.4, outOf: 5, ratings: 12 });
    expect(await club.find!(wanted('Lakes', 'John Green'), {} as Ask)).toBeNull();
  });

  it('are left out when they are silent', async () => {
    const [club] = new InfoSources([], registry(outside('club', () => Promise.reject(new TypeError('private text'))))).all();
    await expect(club.find!(book, {} as Ask)).rejects.toMatchObject({ kind: 'broken', message: 'TypeError' });
  });
});
