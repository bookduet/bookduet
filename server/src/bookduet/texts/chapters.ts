export interface TextChapter {
  title: string | null;
  sentences: string[];
  /** How many of them each paragraph has. */
  paragraphs: number[];
}

/** What a voice reads aloud: the text without notes, pictures and tables of contents. */
export interface BookText {
  language: string | null;
  chapters: TextChapter[];
}

const begun = (title: string | null) => ({ title, sentences: [], paragraphs: [], saysMore: false });

/** Puts paragraphs into chapters as they come. */
export class ChapterMaker {
  private readonly chapters: (TextChapter & { saysMore: boolean })[] = [begun(null)];
  private heading: string[] | null = null;

  say(paragraph: string[]): void {
    this.last.sentences.push(...paragraph);
    this.last.paragraphs.push(paragraph.length);
    if (this.heading) this.heading.push(...paragraph);
    else this.last.saysMore = true;
  }

  /** What is said until [headingEnds] is the title of a new chapter. */
  headingStarts(): void {
    this.start(null);
    this.heading = [];
  }

  headingEnds(): void {
    this.last.title = this.heading?.map((line) => line.replace(/\.+$/, '')).join('. ') || null;
    this.heading = null;
  }

  start(title: string | null): void {
    this.chapters.push(begun(title));
  }

  /** "Part one" above "Chapter 1" is read with it, not as a chapter of three seconds. */
  all(): TextChapter[] {
    const all: TextChapter[] = [];
    let before: Omit<TextChapter, 'title'> = { sentences: [], paragraphs: [] };
    const spoken = this.chapters.filter(({ sentences }) => sentences.length > 0);
    for (const [index, { title, saysMore, ...text }] of spoken.entries()) {
      before = { sentences: [...before.sentences, ...text.sentences], paragraphs: [...before.paragraphs, ...text.paragraphs] };
      if (!saysMore && index < spoken.length - 1) continue;
      all.push({ title, ...before });
      before = { sentences: [], paragraphs: [] };
    }
    return all;
  }

  private get last() {
    return this.chapters[this.chapters.length - 1];
  }
}
