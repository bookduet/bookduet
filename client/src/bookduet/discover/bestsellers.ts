import type { BestsellerList } from '@bookorbit/types'

type Placed = BestsellerList['books'][number]

/** Those with a score in the order of the server, the best first, and those nobody rated. Without ratings in the order of the shop. */
export function byScore(books: readonly Placed[], hidesRatings: boolean): { rated: Placed[]; unrated: Placed[] } {
  if (hidesRatings) return { rated: [...books].sort((a, b) => a.place - b.place), unrated: [] }
  return { rated: books.filter(({ score }) => score), unrated: books.filter(({ score }) => !score) }
}
