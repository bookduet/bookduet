import { ref, shallowRef } from 'vue'
import type { BookCard, BookDetail, WhyNotMade } from '@bookorbit/types'
import { bookFormatCodes } from '@/features/book/lib/book-formats'
import { api } from '@/lib/api'
import { jsonBody } from '@/lib/api-json'
import type { Unread } from './readable'

/** A book of the library, to be chosen for a voice. */
export interface Choice extends Unread {
  id: number
  title: string | null
  authors: string[]
  formats: string[]
  coverVersion: string | null
}

export const choiceOf = (book: BookCard): Choice => ({
  id: book.id,
  title: book.title,
  authors: book.authors,
  files: book.files,
  formats: bookFormatCodes(book.files),
  language: book.language,
  coverVersion: book.hasCover ? book.coverVersion : null,
})

const choiceOfDetail = (book: BookDetail): Choice => ({
  id: book.id,
  title: book.title,
  authors: book.authors.map(({ name }) => name),
  files: book.files,
  formats: bookFormatCodes(book.files),
  language: book.language,
  coverVersion: book.coverSource ? book.coverVersion : null,
})

const REASONS: readonly string[] = ['format', 'locked', 'damaged', 'pictures'] satisfies WhyNotMade[]

/** Has the server read a book of its library ahead. */
export function useAdding() {
  /** The one that is chosen. */
  const book = shallowRef<Choice | null>(null)
  const isBusy = ref(false)
  /** Why it didn't work: with the book, or with the asking. */
  const wrong = ref<WhyNotMade | 'load' | 'save' | null>(null)
  /** Goes up with every book that is opened, and when none is wanted any more. */
  let turn = 0

  function choose(chosen: Choice | null): void {
    turn++
    book.value = chosen
    wrong.value = null
  }

  /** Chooses the one with this [id], which its own page asks for. */
  async function open(id: number): Promise<void> {
    choose(null)
    const mine = turn
    const found = await api(`/api/v1/books/${id}`)
      .then(async (response) => (response.ok ? choiceOfDetail((await response.json()) as BookDetail) : null))
      .catch(() => null)
    if (turn !== mine) return
    if (found) book.value = found
    else wrong.value = 'load'
  }

  /** The key that it is made under, or null when it didn't work. */
  async function add(voice: string, atNight: boolean): Promise<string | null> {
    if (!book.value || isBusy.value) return null
    isBusy.value = true
    wrong.value = null
    try {
      const response = await api('/api/v1/bookduet/made', jsonBody('POST', { bookId: book.value.id, voice, atNight }))
      const answer = (await response.json()) as { key?: string; errorCode?: string }
      if (response.ok && answer.key) return answer.key
      wrong.value = answer.errorCode && REASONS.includes(answer.errorCode) ? (answer.errorCode as WhyNotMade) : 'save'
    } catch {
      wrong.value = 'save'
    } finally {
      isBusy.value = false
    }
    return null
  }

  return { book, isBusy, wrong, choose, open, add }
}
