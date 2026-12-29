import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { Drops } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'

const OFTEN = 10_000
const SELDOM = 5 * 60_000

/** Shared, so that the number in the sidebar goes down with each answer on the page. */
const drops = ref<Drops | null>(null)
const failed = ref(false)

async function load(): Promise<void> {
  const response = await api('/api/v1/bookduet/drops').catch(() => null)
  failed.value = !response?.ok
  if (response?.ok) drops.value = (await response.json()) as Drops
}

type Answered = 'done' | 'busy' | 'failed'

async function send(path: string, method: 'PUT' | 'POST', body: object): Promise<Answered> {
  const headers = { 'Content-Type': 'application/json' }
  const response = await api(`/api/v1/bookduet/drops/${path}`, { method, headers, body: JSON.stringify(body) }).catch(() => null)
  const error = response && !response.ok ? ((await response.json().catch(() => null)) as { errorCode?: string } | null) : null
  await load()
  if (response?.ok) return 'done'
  return error?.errorCode === 'LIBRARY_BUSY' || error?.errorCode === 'MERGE_IN_PROGRESS' ? 'busy' : 'failed'
}

export function useDrops() {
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
  const { user } = useAuth()
  const isOwner = computed(() => user.value?.isSuperuser === true)
  useIntervalFn(() => void (isOwner.value && load()), SELDOM, { immediateCallback: true })
  return computed(() => (isOwner.value ? (drops.value?.questions.length ?? 0) : null))
}
