import { useLocalStorage } from '@vueuse/core'
import { computed, ref } from 'vue'
import { i18n } from '@/i18n'
import { COUNTRIES, countryOfBrowser } from '../countries'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'

const chosen = useLocalStorage<string>('bookduet-country', '')

/**
 * Whose shops, prices and bestsellers are shown: where the reader's app is, else their browser, until another is chosen.
 * Empty until that is known.
 */
export function useCountry() {
  const { choice, ask } = useWebsiteChoice()
  const isAsked = ref(false)
  void ask().finally(() => (isAsked.value = true))
  const home = computed(() => choice.value?.country ?? (choice.value || isAsked.value ? (countryOfBrowser() ?? 'GB') : ''))
  const country = computed({
    get: () => (COUNTRIES.includes(chosen.value) ? chosen.value : home.value),
    set: (value: string) => (chosen.value = value),
  })
  const countries = computed(() => {
    const names = new Intl.DisplayNames([i18n.global.locale.value], { type: 'region' })
    return COUNTRIES.map((id) => ({ id, name: names.of(id) ?? id })).sort((a, b) => a.name.localeCompare(b.name, i18n.global.locale.value))
  })
  return { country, countries }
}
