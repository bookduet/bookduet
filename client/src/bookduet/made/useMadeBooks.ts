import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { MadeBook, ServerVoice } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'

const PATH = '/api/v1/bookduet/made'
const OFTEN = 5_000
const SELDOM = 5 * 60_000

/** Shared, so that the sidebar knows what the page knows. Whoever signs in next doesn't see it. */
const loaded = ref<{ by: number; books: MadeBook[] } | null>(null)
/** The questions have numbers. An answer to one before [seen] comes too late: it may still have what was just taken away. */
let asked = 0
let seen = 0

function useShared() {
  const { user } = useAuth()
  const books = computed(() => (loaded.value && loaded.value.by === user.value?.id ? loaded.value.books : null))

  /** False when there is no answer. */
  async function load(): Promise<boolean> {
    const by = user.value?.id
    if (by === undefined) return true
    const mine = ++asked
    try {
      const response = await api(PATH)
      if (!response.ok) return false
      const answer = (await response.json()) as { books: MadeBook[] }
      if (by === user.value?.id && mine > seen) {
        seen = mine
        loaded.value = { by, books: answer.books }
      }
      return true
    } catch {
      return false
    }
  }
  return { books, load }
}

/** The books that the server reads ahead for this reader, and what can be done with them. */
export function useMadeBooks() {
  const { books, load } = useShared()
  const failed = ref(false)
  const isBusy = ref(false)
  const names = ref<Record<string, string>>({})

  const refresh = async () => void (failed.value = !(await load()))

  async function loadNames(): Promise<void> {
    const response = await api('/api/v1/bookduet/voices').catch(() => null)
    const answer = response?.ok ? ((await response.json().catch(() => null)) as { voices: ServerVoice[] } | null) : null
    names.value = Object.fromEntries((answer?.voices ?? []).map(({ id, name }) => [id, name]))
  }

  /** False when it didn't work. */
  async function change(key: string, how: 'stop' | 'go' | 'take'): Promise<boolean> {
    isBusy.value = true
    const path = `${PATH}/${encodeURIComponent(key)}`
    const response = await (how === 'take' ? api(path, { method: 'DELETE' }) : api(`${path}/${how}`, { method: 'POST' })).catch(() => null)
    seen = asked
    await refresh()
    isBusy.value = false
    return response?.ok ?? false
  }

  void loadNames()
  useIntervalFn(refresh, OFTEN, { immediateCallback: true })

  /** A voice that is no longer offered goes by its id, which is its name in Latin letters. */
  const nameOf = (voice: string) => names.value[voice] ?? voice.charAt(0).toUpperCase() + voice.slice(1)
  return { books, failed, isBusy, nameOf, change }
}

/** Whether there is anything to see on the page. */
export function useHasMadeBooks() {
  const { books, load } = useShared()
  useIntervalFn(() => void load(), SELDOM, { immediateCallback: true })
  return computed(() => !!books.value?.length)
}
