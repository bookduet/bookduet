import type { MadeText } from '@bookorbit/types'

/** Of a longer paragraph a part is as good. The server and the phone take the same parts. */
const MOST = 100

/** Where a sentence stands: a voice pauses and raises its tone by that. Nothing when the text doesn't tell. */
export function aroundOf({ sentences, paragraphs }: MadeText, sentence: number): { paragraph?: string[]; at?: number; next?: string } {
  let from = 0
  for (const many of paragraphs ?? []) {
    if (sentence < from + many) {
      const start = sentence - ((sentence - from) % MOST)
      const end = Math.min(start + MOST, from + many)
      return { paragraph: sentences.slice(start, end), at: sentence - start, next: sentences[end] }
    }
    from += many
  }
  return {}
}
