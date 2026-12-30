import { i18n } from '@/i18n'

/** The services call themselves the same in every language. */
const NAMES: Record<string, string> = {
  kindle: 'Kindle',
  audible: 'Audible',
  goodreads: 'Goodreads',
  storygraph: 'StoryGraph',
  livelib: 'LiveLib',
  fantlab: 'FantLab',
  hardcover: 'Hardcover',
}

/** Whether it is of a service. A table, or what the reader said, only has a description. */
export const isService = (source: string) => source in NAMES

/** Where a history or some reading came from. */
export function nameOfSource(source: string): string {
  const { t } = i18n.global
  if (source === 'here') return 'BookDuet'
  if (source === 'phone') return t('bookduet.reading.phone')
  if (source === 'said') return t('bookduet.reading.said')
  return NAMES[source] ?? t('bookduet.reading.table')
}
