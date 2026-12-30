import type { Locale } from '@bookorbit/types'
import { withOurName } from '@/bookduet/brand/brand'
import en from './en.json'
import ru from './ru.json'

type MessageTree = Parameters<typeof withOurName>[0]

/** In other languages our texts are English. */
const OURS: Partial<Record<Locale, MessageTree>> = { en, ru }

/** Where BookOrbit looks for the name of a field to sort and filter by. The one we added is called the same in each. */
const FIELD_NAMES = [
  ['book', 'sort', 'fields'],
  ['book', 'filter', 'fields'],
]

/** BookOrbit's texts with our name, and ours under `bookduet`. */
export function withOurTexts<T extends MessageTree>(messages: T, locale: Locale): T {
  const ours = OURS[locale]
  const all: MessageTree = { ...withOurName(messages), ...(ours && { bookduet: ours }) }
  return FIELD_NAMES.reduce((tree, path) => withName(tree, path, (ours ?? en).readersScore as string), all) as T
}

function withName(tree: MessageTree, [first, ...rest]: string[], name: string): MessageTree {
  if (first === undefined) return { ...tree, readersScore: name }
  const inside = tree[first]
  return typeof inside === 'object' ? { ...tree, [first]: withName(inside, rest, name) } : tree
}
