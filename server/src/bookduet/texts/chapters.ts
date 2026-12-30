export interface TextChapter {
  title: string | null;
  sentences: string[];
}

/** What a voice reads aloud: the text without notes, pictures and tables of contents. */
export interface BookText {
  language: string | null;
  chapters: TextChapter[];
}

/** Puts sentences into chapters as they come. */
export class ChapterMaker {
  private readonly chapters: (TextChapter & { saysMore: boolean })[] = [{ title: null, sentences: [], saysMore: false }];
  private heading: string[] | null = null;

  say(sentence: string): void {
    this.last.sentences.push(sentence);
    if (this.heading) this.heading.push(sentence);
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
    this.chapters.push({ title, sentences: [], saysMore: false });
  }

  /** "Part one" above "Chapter 1" is read with it, not as a chapter of three seconds. */
  all(): TextChapter[] {
    const all: TextChapter[] = [];
    let before: string[] = [];
    const spoken = this.chapters.filter(({ sentences }) => sentences.length > 0);
    for (const [index, { title, sentences, saysMore }] of spoken.entries()) {
      before = [...before, ...sentences];
      if (!saysMore && index < spoken.length - 1) continue;
      all.push({ title, sentences: before });
      before = [];
    }
    return all;
  }

  private get last() {
    return this.chapters[this.chapters.length - 1];
  }
}
