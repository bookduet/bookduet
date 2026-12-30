import { computed, ref } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import type { WordCorrection } from '@bookorbit/types'
import { api } from '@/lib/api'
import { sharedAnswer } from '../sharedAnswer'

const PATH = '/api/v1/bookduet/voices/corrections'
const EVERY = 30_000

export const useSharedCorrections = sharedAnswer<{ corrections: WordCorrection[] }>(PATH)

/** The words that this reader wants to hear said otherwise. They are corrected in the app. */
export function useCorrections() {
  const { answer, load, reload } = useSharedCorrections()
  const corrections = computed(() => answer.value?.corrections ?? [])
  const failed = ref(false)
  const isBusy = ref(false)

  /** False when it didn't work. */
  async function takeBack(id: number): Promise<boolean> {
    isBusy.value = true
    const response = await api(`${PATH}/${id}`, { method: 'DELETE' }).catch(() => null)
    failed.value = !(await reload())
    isBusy.value = false
    return response?.ok ?? false
  }

  useIntervalFn(async () => void (failed.value = !(await load())), EVERY, { immediateCallback: true })
  return { corrections, failed, isBusy, takeBack }
}
