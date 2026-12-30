/** Where a reader is in a book: both count from 0. */
export interface Place {
  chapter: number
  sentence: number
}

const nameOf = (userId: number, key: string) => `bookduet:listening:${userId}:${key}`

/** Where this reader stopped, in this browser. */
export function placeIn(userId: number, key: string): Place | null {
  try {
    const { chapter, sentence } = JSON.parse(localStorage.getItem(nameOf(userId, key)) ?? '{}') as Partial<Place>
    return Number.isInteger(chapter) && Number.isInteger(sentence) ? { chapter: chapter!, sentence: sentence! } : null
  } catch {
    return null
  }
}

/** A browser that keeps nothing begins at the front each time. */
export function keepPlace(userId: number, key: string, place: Place): void {
  try {
    localStorage.setItem(nameOf(userId, key), JSON.stringify(place))
  } catch {
    // Private windows may refuse.
  }
}

/**
 * The place [by] sentences further, over chapters that have none. [counts] are the sentences of each chapter.
 * Before the front it is the front; after the end there is none.
 */
export function further(counts: readonly number[], { chapter, sentence }: Place, by: number): Place | null {
  let at = sentence + by
  while (at < 0 && chapter > 0) at += counts[--chapter] ?? 0
  if (at < 0) return further(counts, { chapter: 0, sentence: 0 }, 0)
  while (chapter < counts.length) {
    const count = counts[chapter] ?? 0
    if (at < count) return { chapter, sentence: at }
    at -= count
    chapter++
  }
  return null
}
