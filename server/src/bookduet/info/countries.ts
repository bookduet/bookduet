/** Where Amazon has a site of its own. Everywhere else people use the American. */
const AMAZON: Record<string, string> = {
  ...{ GB: 'co.uk', IE: 'ie', DE: 'de', AT: 'de', FR: 'fr', IT: 'it', ES: 'es', NL: 'nl', BE: 'com.be', SE: 'se', PL: 'pl', TR: 'com.tr' },
  ...{ CA: 'ca', MX: 'com.mx', BR: 'com.br', AU: 'com.au', NZ: 'com.au', JP: 'co.jp', IN: 'in', SG: 'sg', AE: 'ae', SA: 'sa' },
};
const AUDIBLE: Record<string, string> = {
  ...{ GB: 'co.uk', IE: 'co.uk', DE: 'de', AT: 'de', FR: 'fr', IT: 'it', ES: 'es' },
  ...{ CA: 'ca', BR: 'com.br', AU: 'com.au', NZ: 'com.au', JP: 'co.jp', IN: 'in' },
};

export const amazonSite = (country: string) => `amazon.${AMAZON[country] ?? 'com'}`;
export const audibleSite = (country: string) => `audible.${AUDIBLE[country] ?? 'com'}`;

/** The language most people there read. */
export const languageIn = (country: string) => new Intl.Locale(`und-${country}`).maximize().language;

/** A price as people there write it. */
export function priceIn(country: string, amount: number, currency: string): string {
  return new Intl.NumberFormat(`${languageIn(country)}-${country}`, { style: 'currency', currency }).format(amount);
}
