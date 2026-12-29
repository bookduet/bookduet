import type { Locale } from '@bookorbit/types'
import { withOurName } from '@/bookduet/brand/brand'
import en from './en.json'
import ru from './ru.json'

type MessageTree = Parameters<typeof withOurName>[0]

/** In other languages our texts are English. */
const OURS: Partial<Record<Locale, MessageTree>> = { en, ru }

/** BookOrbit's texts with our name, and ours under `bookduet`. */
export function withOurTexts<T extends MessageTree>(messages: T, locale: Locale): T {
  const ours = OURS[locale]
  return { ...withOurName(messages), ...(ours && { bookduet: ours }) }
}
