import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { MadeBook } from '@bookorbit/types'
import { api } from '@/lib/api'
import { sharedAnswer } from '../sharedAnswer'
import { useOfferedVoices } from '../voices/useOfferedVoices'
import { useSharedCorrections } from './useCorrections'

const PATH = '/api/v1/bookduet/made'
const OFTEN = 5_000
const VOICES_EVERY = 30_000
const SELDOM = 5 * 60_000

const useShared = sharedAnswer<{ books: MadeBook[] }>(PATH)

/** The books that the server reads ahead for this reader, and what can be done with them. */
export function useMadeBooks() {
  const { answer, load, reload } = useShared()
  const books = computed(() => answer.value?.books ?? null)
  const failed = ref(false)
  const isBusy = ref(false)
  const offered = useOfferedVoices()
  /** Null until the server says which it has. */
  const voices = computed(() => offered.answer.value?.voices ?? null)
  const areSilent = ref(false)

  /** False when it didn't work. */
  async function change(key: string, how: 'stop' | 'go' | 'take'): Promise<boolean> {
    isBusy.value = true
    const path = `${PATH}/${encodeURIComponent(key)}`
    const response = await (how === 'take' ? api(path, { method: 'DELETE' }) : api(`${path}/${how}`, { method: 'POST' })).catch(() => null)
    failed.value = !(await reload())
    isBusy.value = false
    return response?.ok ?? false
  }

  useIntervalFn(async () => void (failed.value = !(await load())), OFTEN, { immediateCallback: true })
  useIntervalFn(async () => void (areSilent.value = !(await offered.load())), VOICES_EVERY, { immediateCallback: true })

  /** A voice that is no longer offered goes by its id, which is its name in Latin letters. */
  const nameOf = (voice: string) => voices.value?.find(({ id }) => id === voice)?.name ?? voice.charAt(0).toUpperCase() + voice.slice(1)
  return { books, voices, areSilent, failed, isBusy, nameOf, change, reload }
}

/** Whether there is anything to see or to do on the page. */
export function useHasMadeBooks() {
  const { answer, load } = useShared()
  const words = useSharedCorrections()
  const offered = useOfferedVoices()
  useIntervalFn(() => void Promise.all([load(), words.load(), offered.load()]), SELDOM, { immediateCallback: true })
  return computed(() => !!answer.value?.books.length || !!words.answer.value?.corrections.length || !!offered.answer.value?.voices.length)
}
