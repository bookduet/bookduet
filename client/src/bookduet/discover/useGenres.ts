import { computed } from 'vue'
import type { GenreChoice } from '@bookorbit/types'
import { i18n } from '@/i18n'
import { useAnswer } from '../useAnswer'

/** Every genre, by its name in the reader's language. */
export function useGenres() {
  const locale = i18n.global.locale
  const { answer } = useAnswer<GenreChoice[]>(() => `/api/v1/bookduet/website/genres/${locale.value}`)
  const genres = computed(() => [...(answer.value ?? [])].sort((a, b) => a.name.localeCompare(b.name, locale.value)))
  return { genres }
}
