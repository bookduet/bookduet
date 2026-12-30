import type { Bestsellers, HomePart, SuggestedRowKind } from '@bookorbit/types'
import { i18n } from '@/i18n'

export const nameOf = (part: HomePart) => i18n.global.t(`bookduet.home.parts.${part}`)

/** The rows of suggestions that may be on Home. */
export const PART_OF: Partial<Record<SuggestedRowKind, HomePart>> = {
  BecauseOf: 'BecauseOf',
  LovedInGenres: 'Loved',
  Short: 'Short',
  NowAsAudio: 'Audio',
}

/** Two such parts are side by side where there is room, and one alone is as wide as the page. */
export const HALF = 'min-w-0 flex-[1_1_max(20rem,40%)]'
export const WHOLE = 'min-w-0 flex-[1_1_100%]'

/** Of the button that brings back what was taken away. */
export const ARRANGE = 'bookduet-arrange'

/** How many books a row has before "See all". */
export const IN_ROW = 6

/** The list with this id, or the first one of books. */
export function listOf(answer: Bestsellers | null, id?: string) {
  const lists = answer?.lists ?? []
  return lists.find((list) => list.id === id) ?? lists.find(({ audio }) => !audio) ?? lists[0]
}
