import { sentencesIn } from './sentences';

const NOTE_MARK = /^\s*(?:[[({]?\d{1,3}[\])}]?|[*†‡]+)\s*$/;

/** What a number behind it goes on with. */
const OPENING = '({:/§-\u2010\u2011\u2012\u2013';

const SPACE = /[\p{Z}\t-\r]/gu;

interface Element {
  silent: boolean;
  block: boolean;
  /** Where a link starts in what is heard. */
  link: number | null;
}

/** Hears a document element by element and says its sentences. */
export class Telling {
  private readonly inside: Element[] = [{ silent: false, block: true, link: null }];
  private heard = '';

  constructor(
    private readonly language: string | null,
    private readonly say: (paragraph: string[]) => void,
  ) {}

  open({ silent = false, block = true, isLink = false } = {}): void {
    if (block) this.flush();
    this.inside.push({ silent: silent || this.isSilent, block, link: isLink ? this.heard.length : null });
  }

  close(): void {
    const closed = this.inside.pop();
    if (closed?.block) this.flush();
    if (closed && closed.link !== null) this.skipNoteMark(closed.link);
  }

  text(text: string): void {
    if (!this.isSilent) this.heard += text;
  }

  /** What was heard is all of a paragraph. */
  flush(): void {
    // A line that ends in the file doesn't end the sentence.
    const text = this.heard.replace(SPACE, ' ');
    this.heard = '';
    const sentences = sentencesIn(text, this.language);
    if (sentences.length) this.say(sentences);
  }

  /**
   * A number right behind a word, that leads elsewhere, is for the eye: few books say which links are notes. In "(12)"
   * or "3:16" it belongs to the text, and in "[12]" it is a note as well.
   */
  private skipNoteMark(from: number): void {
    const before = this.heard[from - 1];
    if (!before || from > this.heard.length || before.trim() === '' || OPENING.includes(before)) return;
    if (NOTE_MARK.test(this.heard.slice(from))) this.heard = this.heard.slice(0, from);
  }

  private get isSilent(): boolean {
    return this.inside[this.inside.length - 1].silent;
  }
}
