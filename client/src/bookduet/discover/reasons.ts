import type { SuggestedRow, Why } from '@bookorbit/types'
import { i18n } from '@/i18n'
import { formatConjunctionList } from '@/i18n/formatters'

/** Why a book is suggested, in one sentence. Empty when nothing is known of the reader. */
export function reasonOf({ author, because = [], themes = [], likedByAuthor = 0 }: Why & { author: string }): string {
  const { t } = i18n.global
  if (because.includes(author) && likedByAuthor > 0) return t('bookduet.forYou.sameAuthor', { count: likedByAuthor, author })
  if (because.length) return t('bookduet.forYou.because', { names: formatConjunctionList(because) })
  return themes.length ? t('bookduet.forYou.themes', { names: formatConjunctionList(themes) }) : ''
}

/** What a row is called, and what more there is to say of it. */
export function namesOf({ kind, about }: SuggestedRow): { title: string; hint: string } {
  const { t } = i18n.global
  if (kind === 'Genre') return { title: about ?? '', hint: '' }
  if (kind === 'LovedInGenres' && !about) return { title: t('bookduet.forYou.rows.loved'), hint: '' }
  const hint = kind === 'LovedInGenres' ? t('bookduet.forYou.lovedHint') : ''
  return { title: t(`bookduet.forYou.rows.${kind}`, { about: about ?? '' }), hint }
}
