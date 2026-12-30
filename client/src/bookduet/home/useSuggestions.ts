import { effectScope, inject, provide, type InjectionKey } from 'vue'
import { useI18n } from 'vue-i18n'
import type { ForYou } from '@bookorbit/types'
import { useAnswer } from '../useAnswer'

type Suggestions = ReturnType<typeof useAnswer<ForYou>>
const ASKED: InjectionKey<(mine: boolean) => Suggestions> = Symbol('suggestions of Home')

/** Several parts of Home show the same suggestions. They are asked for when the first of these parts is there. */
export function provideSuggestions(): void {
  const { locale } = useI18n()
  // Not of the part that asks first, as it may be taken away before the others.
  const scope = effectScope()
  const all = new Map<boolean, Suggestions>()
  provide(ASKED, (mine) => {
    const there = all.get(mine)
    if (there) return there
    const said = () => new URLSearchParams({ language: locale.value.slice(0, 2), ...(mine && { mine: 'true' }) })
    const asked = scope.run(() => useAnswer<ForYou>(() => `/api/v1/bookduet/taste/for-you?${said()}`))!
    all.set(mine, asked)
    return asked
  })
}

export function useSuggestions(mine: boolean): Suggestions {
  const suggestions = inject(ASKED)
  if (!suggestions) throw new Error('These parts belong on Home')
  return suggestions(mine)
}
