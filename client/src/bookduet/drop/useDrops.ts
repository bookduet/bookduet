import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { Drops } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'

const OFTEN = 10_000
const SELDOM = 5 * 60_000

/** Shared, so that the number in the sidebar goes down with each answer on the page. Whoever signs in next doesn't see it. */
const loaded = ref<{ by: number; drops: Drops } | null>(null)
const failed = ref(false)

type Answered = 'done' | 'busy' | 'merging' | 'failed'
const BUSY: Record<string, Answered> = { LIBRARY_BUSY: 'busy', MERGE_IN_PROGRESS: 'merging' }

function useShared() {
  const { user } = useAuth()
  const isOwner = computed(() => user.value?.isSuperuser === true)
  const drops = computed(() => (loaded.value && loaded.value.by === user.value?.id ? loaded.value.drops : null))

  async function load(): Promise<void> {
    const by = user.value?.id
    const response = await api('/api/v1/bookduet/drops').catch(() => null)
    if (by === undefined || by !== user.value?.id) return
    failed.value = !response?.ok
    if (response?.ok) loaded.value = { by, drops: (await response.json()) as Drops }
  }
  return { isOwner, drops, load }
}

export function useDrops() {
  const { drops, load } = useShared()

  async function send(path: string, method: 'PUT' | 'POST', body: object): Promise<Answered> {
    const headers = { 'Content-Type': 'application/json' }
    const response = await api(`/api/v1/bookduet/drops/${path}`, { method, headers, body: JSON.stringify(body) }).catch(() => null)
    const error = response && !response.ok ? ((await response.json().catch(() => null)) as { errorCode?: string } | null) : null
    await load()
    return response?.ok ? 'done' : (BUSY[error?.errorCode ?? ''] ?? 'failed')
  }

  useIntervalFn(load, OFTEN, { immediateCallback: true })
  return {
    drops,
    failed,
    choose: (libraryId: number) => send('library', 'PUT', { libraryId }),
    answer: (id: number, same: boolean) => send(`questions/${id}`, 'POST', { same }),
  }
}

/** How many questions wait for the owner of the server. Nobody else has any. */
export function useDropQuestions() {
  const { isOwner, drops, load } = useShared()
  useIntervalFn(() => void (isOwner.value && load()), SELDOM, { immediateCallback: true })
  return computed(() => (isOwner.value ? (drops.value?.waiting ?? 0) : null))
}
