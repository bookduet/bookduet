import type { Readable } from 'stream';

import { authorOf, dayOf, titleAndSeries } from '../../files/cells';
import { textOf } from '../../files/encoding';
import { found, HistoryProblem, type FoundNote, type FoundPast } from '../../files/found';
import { bookOf } from '../../files/limits';

const BETWEEN = '==========';
const LONGEST_NOTE = 20_000;
/** Of all books together: far more than anybody marks in a lifetime. */
const MOST_LETTERS = 20_000_000;
/** What says "note" and not "highlight" on a device in one of these languages. */
const NOTE = /note|заметка|notiz|nota|нотатка|notatka|notitie/;
const BOOKMARK = /bookmark|закладк|lesezeichen|signet|marcador|segnalibro|zakładka/;
const NAME = /^(.*)\(([^()]*(?:\([^()]*\)[^()]*)?)\)$/;

/** The books in "My Clippings.txt" with what the reader marked in them. None in any other text. */
export class Clippings {
  /** By the line with the title and the author. */
  private readonly books = new Map<string, Map<string, FoundNote>>();
  private letters = 0;

  async read(content: Readable): Promise<void> {
    let clip: string[] = [];
    let room = LONGEST_NOTE;
    for await (const line of shortLines(textOf(content))) {
      if (line.startsWith(BETWEEN)) {
        this.keep(clip);
        clip = [];
        room = LONGEST_NOTE;
      } else if (room > 0) {
        clip.push(line.trim());
        room -= line.length + 1;
      }
    }
  }

  /** A title with the author in brackets, what it is and when, an empty line, and the words. */
  private keep(clip: readonly string[]): void {
    const lines = clip.slice(clip.findIndex(Boolean));
    if (!clip.some(Boolean) || lines.length < 2) return;
    this.letters += lines.reduce((sum, line) => sum + line.length, 0);
    if (this.letters > MOST_LETTERS) throw new HistoryProblem('too-large');
    const on = dayOf(lines[1].slice(lines[1].lastIndexOf('|') + 1));
    const words = lines.slice(2).join('\n').trim() || null;
    const kind = lines[1].toLowerCase().split('|')[0];
    const isNote = !BOOKMARK.test(kind) && NOTE.test(kind);
    const note =
      words === null || BOOKMARK.test(kind) ? { text: null, note: null, on } : { text: isNote ? null : words, note: isNote ? words : null, on };
    bookOf(this.books, lines[0], () => new Map()).set(JSON.stringify(note), note);
  }

  found(): FoundPast[] {
    return [...this.books].map(([line, all]) => {
      const [, name, author] = NAME.exec(line) ?? [line, line, ''];
      const notes = [...all.values()];
      const days = notes.flatMap(({ on }) => on ?? []).sort();
      return found({
        ...titleAndSeries(name),
        author: authorOf(author),
        startedOn: days[0] ?? null,
        opened: true,
        notes: notes.filter(({ text, note }) => text !== null || note !== null),
      });
    });
  }
}

/** What is too long for a line of words is left out: a file without line ends must not fill the memory. */
async function* shortLines(texts: AsyncIterable<string>): AsyncGenerator<string> {
  let line = '';
  let isBegun = false;
  for await (const text of texts) {
    let from = 0;
    for (let end = text.indexOf('\n'); end >= 0; end = text.indexOf('\n', from)) {
      yield line + text.slice(from, Math.min(end, from + LONGEST_NOTE - line.length));
      [line, isBegun, from] = ['', false, end + 1];
    }
    if (from < text.length) {
      line += text.slice(from, from + LONGEST_NOTE - line.length);
      isBegun = true;
    }
  }
  if (isBegun) yield line;
}
