import type { ShownBook } from '@bookorbit/types'
import type { RouteLocationRaw } from 'vue-router'

/** A book of the library has its own page. */
export function pageOf({ key, bookId }: Pick<ShownBook, 'key' | 'bookId'>): RouteLocationRaw {
  return bookId ? { name: 'book-detail', params: { bookId } } : { name: 'bookduet-book', params: { key } }
}

/** What to say of a book in a list. One that can be had is the only one with something to do. */
export function wordOf({ state, mark }: Pick<ShownBook, 'state' | 'mark'>): 'get' | 'want' | 'never' | 'yours' | 'reading' | 'read' {
  if (state) return ({ Yours: 'yours', Reading: 'reading', Read: 'read' } as const)[state]
  return mark === 'Want' ? 'want' : mark === 'Never' ? 'never' : 'get'
}

export const isRead = ({ state }: Pick<ShownBook, 'state'>) => state === 'Read'
