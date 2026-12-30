import { languageSubtagOf, type ServerVoice, type WhyNotMade } from '@bookorbit/types'

/** The formats that the server takes apart. */
const FORMATS = ['epub', 'kepub', 'fb2', 'azw3', 'azw', 'mobi']

/** What is known of a book before the server opens its file. */
export interface Unread {
  files: readonly { format: string | null }[]
  language: string | null
}

/** Those that speak the book's language. All when nobody knows it. */
export function voicesFor({ language }: Unread, voices: readonly ServerVoice[]): readonly ServerVoice[] {
  const spoken = languageSubtagOf(language)
  return spoken ? voices.filter((voice) => voice.language === spoken) : voices
}

/** Why none of [voices] can read a book, or null when one can. */
export function whyNot(book: Unread, voices: readonly ServerVoice[]): WhyNotMade | 'language' | null {
  if (!book.files.some(({ format }) => format && FORMATS.includes(format.toLowerCase()))) return 'format'
  return voicesFor(book, voices).length ? null : 'language'
}
