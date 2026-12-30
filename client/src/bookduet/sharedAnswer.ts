import { computed, shallowRef } from 'vue'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'

/** What the server answers at [path], shared so that the sidebar knows what the page knows. Whoever signs in next doesn't see it. */
export function sharedAnswer<T>(path: string) {
  const loaded = shallowRef<{ by: number; answer: T } | null>(null)
  /** The questions have numbers. An answer to one before [seen] comes too late: it may still have what was just taken away. */
  let asked = 0
  let seen = 0

  return function useShared() {
    const { user } = useAuth()
    const answer = computed(() => (loaded.value && loaded.value.by === user.value?.id ? loaded.value.answer : null))

    /** False when there is no answer. */
    async function load(): Promise<boolean> {
      const by = user.value?.id
      if (by === undefined) return true
      const mine = ++asked
      try {
        const response = await api(path)
        if (!response.ok) return false
        const read = (await response.json()) as T
        if (by === user.value?.id && mine > seen) {
          seen = mine
          loaded.value = { by, answer: read }
        }
        return true
      } catch {
        return false
      }
    }

    /** Something was changed: what was asked before that is of no use, and it is asked again. */
    function reload(): Promise<boolean> {
      seen = asked
      return load()
    }
    /** What is on its way to the server is the answer from now on. */
    function keep(changed: T): void {
      if (user.value?.id === undefined) return
      seen = asked
      loaded.value = { by: user.value.id, answer: changed }
    }
    return { answer, load, reload, keep }
  }
}
