import { amazonSite, audibleSite, languageIn, priceIn } from './countries';

describe('What differs from country to country', () => {
  it('knows the shops of a country, and the American where there is none', () => {
    expect([amazonSite('GB'), amazonSite('NZ'), amazonSite('RS')]).toEqual(['amazon.co.uk', 'amazon.com.au', 'amazon.com']);
    expect([audibleSite('IE'), audibleSite('NL')]).toEqual(['audible.co.uk', 'audible.com']);
  });

  it('knows what people read there, and how they write a price', () => {
    expect([languageIn('RS'), languageIn('RU'), languageIn('US')]).toEqual(['sr', 'ru', 'en']);
    expect(priceIn('GB', 4.5, 'GBP')).toBe('£4.50');
    expect(priceIn('DE', 4.5, 'EUR').replace(/\s/g, ' ')).toBe('4,50 €');
  });
});
