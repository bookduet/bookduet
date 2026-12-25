import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { SiteProblem } from '../../info-source';
import { Audible } from '.';

const recording = (asin: string, narrator: string, story: [number, number], voice: [number, number], title = 'The Fifth Kingdom') => ({
  asin,
  title,
  language: 'english',
  runtime_length_min: 700,
  authors: [{ name: 'John Green' }],
  narrators: [{ name: narrator }],
  rating: {
    story_distribution: { average_rating: story[0], num_ratings: story[1] },
    performance_distribution: { average_rating: voice[0], num_ratings: voice[1] },
  },
});
const audible = new Audible();

describe('Audible', () => {
  it('counts the story to the book, over its recordings, and the voice to each recording', async () => {
    const products = [
      recording('A1', 'One', [4.5, 300], [4.8, 290]),
      recording('A2', 'Two', [4.1, 100], [3.1, 90]),
      recording('A3', 'X', [1, 9], [1, 9], 'Towers'),
    ];
    const { ask, asked } = fakeAsk({ products: { products } }, { country: 'DE' });
    const found = await audible.find(wanted('The Fifth Kingdom', 'John Green'), ask);
    // (4.5 × 300 + 4.1 × 100) ÷ 400
    expect(found).toMatchObject({ id: 'A1', outOf: 5, ratings: 400, audio: true, minutes: 700, address: 'https://www.audible.de/pd/A1' });
    expect(found!.value).toBeCloseTo(4.4);
    expect(found!.narrations).toEqual([
      { id: 'A1', narrator: 'One', value: 4.8, outOf: 5, ratings: 290, minutes: 700, shop: 'Audible' },
      { id: 'A2', narrator: 'Two', value: 3.1, outOf: 5, ratings: 90, minutes: 700, shop: 'Audible' },
    ]);
    expect(asked[0].address).toMatch(/^https:\/\/api\.audible\.de\//);
  });

  it('gives nothing for another book, and says so when the answer is something else', async () => {
    const find = (answer: unknown) => audible.find(wanted('Towers', 'John Green'), fakeAsk({ products: answer }).ask);
    expect(await find({ products: [recording('A1', 'One', [4, 1], [4, 1])] })).toBeNull();
    expect(await find({ products: [] })).toBeNull();
    await expect(find({ error: 'x' })).rejects.toThrow(SiteProblem);
  });
});
