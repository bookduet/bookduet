import * as cheerio from 'cheerio';

/** The words of a piece of a page, with its paragraphs. */
export function plainText(html: string): string {
  return cheerio
    .load(html.replace(/<br\s*\/?>|<\/p>/gi, '\n'))
    .text()
    .replace(/[^\S\n]+/g, ' ')
    .replace(/ ?\n ?/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}
