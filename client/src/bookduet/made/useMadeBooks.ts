import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { MadeBook, ServerVoice } from '@bookorbit/types'
import { api } from '@/lib/api'
import { sharedAnswer } from './sharedAnswer'
import { useSharedCorrections } from './useCorrections'

const PATH = '/api/v1/bookduet/made'
const OFTEN = 5_000
const SELDOM = 5 * 60_000

const useShared = sharedAnswer<{ books: MadeBook[] }>(PATH)

/** The books that the server reads ahead for this reader, and what can be done with them. */
export function useMadeBooks() {
  const { answer, load, reload } = useShared()
  const books = computed(() => answer.value?.books ?? null)
  const failed = ref(false)
  const isBusy = ref(false)
  const names = ref<Record<string, string>>({})

  async function loadNames(): Promise<void> {
    const response = await api('/api/v1/bookduet/voices').catch(() => null)
    const voices = response?.ok ? ((await response.json().catch(() => null)) as { voices: ServerVoice[] } | null) : null
    names.value = Object.fromEntries((voices?.voices ?? []).map(({ id, name }) => [id, name]))
  }

  /** False when it didn't work. */
  async function change(key: string, how: 'stop' | 'go' | 'take'): Promise<boolean> {
    isBusy.value = true
    const path = `${PATH}/${encodeURIComponent(key)}`
    const response = await (how === 'take' ? api(path, { method: 'DELETE' }) : api(`${path}/${how}`, { method: 'POST' })).catch(() => null)
    failed.value = !(await reload())
    isBusy.value = false
    return response?.ok ?? false
  }

  void loadNames()
  useIntervalFn(async () => void (failed.value = !(await load())), OFTEN, { immediateCallback: true })

  /** A voice that is no longer offered goes by its id, which is its name in Latin letters. */
  const nameOf = (voice: string) => names.value[voice] ?? voice.charAt(0).toUpperCase() + voice.slice(1)
  return { books, failed, isBusy, nameOf, change }
}

/** Whether there is anything to see on the page. */
export function useHasMadeBooks() {
  const { answer, load } = useShared()
  const words = useSharedCorrections()
  useIntervalFn(() => void Promise.all([load(), words.load()]), SELDOM, { immediateCallback: true })
  return computed(() => !!answer.value?.books.length || !!words.answer.value?.corrections.length)
}
