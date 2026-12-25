import { fakeAsk, wanted } from '../../../../../test/bookduet/fake-ask';
import { LibriVox } from '.';

const BOOKS = [
  {
    id: '271',
    title: 'The Fifth Kingdom',
    description: '<p>A prince.</p>',
    language: 'English',
    totaltimesecs: 36030,
    url_librivox: 'https://librivox.org/the-fifth-kingdom/',
    authors: [{ first_name: 'John', last_name: 'Green' }],
    genres: [{ name: 'Fantastic Fiction' }],
  },
];
const librivox = new LibriVox();

describe('LibriVox', () => {
  it('knows how long a free recording is', async () => {
    const { ask, asked } = fakeAsk({ audiobooks: { books: BOOKS } });
    expect(await librivox.find(wanted('The Fifth Kingdom: a novel', 'John Green'), ask)).toBeNull();
    expect(await librivox.find(wanted('The Fifth Kingdom', 'John Green'), ask)).toMatchObject({
      id: '271',
      audio: true,
      minutes: 601,
      text: { language: 'en', text: 'A prince.' },
      genres: ['Fantastic Fiction'],
    });
    expect(asked[1].address).toContain('title=%5EFifth+Kingdom&');
  });

  it('gives nothing when there is none', async () => {
    expect(await librivox.find(wanted('Towers', 'John Green'), fakeAsk({ audiobooks: null }).ask)).toBeNull();
  });
});
