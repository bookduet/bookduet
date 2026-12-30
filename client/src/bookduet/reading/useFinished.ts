import { computed, ref, shallowRef, watch } from 'vue'
import type { ReadBook, ReadBooks } from '@bookorbit/types'
import { api } from '@/lib/api'
import { noonOf, zoneHere } from '../times'
import { useAnswer } from '../useAnswer'

export interface FinishedWish {
  text: string
  year: string
  source: string
}

/** The books that the reader finished, month by month. */
export function useFinished(wish: () => FinishedWish) {
  const path = computed(() => {
    const said = Object.entries(wish()).filter(([, value]) => value)
    return `/api/v1/bookduet/reading/finished?${new URLSearchParams([['zone', zoneHere()], ...said])}`
  })
  const { answer, isLoading, failed, load } = useAnswer<ReadBooks>(() => path.value)
  const more = shallowRef<ReadBook[]>([])
  const isMoreLoading = ref(false)
  const isMoreFailed = ref(false)
  // What was changed may have moved to another month.
  watch(answer, () => (more.value = []))

  const books = computed(() => [...(answer.value?.books ?? []), ...more.value])
  const months = computed(() => {
    const thisYear = String(new Date().getFullYear())
    return (answer.value?.months ?? []).flatMap(({ month, books: count }) => {
      const its = books.value.filter(({ on }) => (on?.slice(0, 7) ?? '') === month)
      const at = month ? noonOf(`${month}-01`) : null
      return its.length ? [{ month, at, isThisYear: month.startsWith(thisYear), count, books: its }] : []
    })
  })

  async function loadMore(): Promise<void> {
    const of = path.value
    isMoreLoading.value = true
    const response = await api(`${of}&skip=${books.value.length}`).catch(() => null)
    const next = response?.ok ? ((await response.json().catch(() => null)) as ReadBooks | null) : null
    isMoreLoading.value = false
    if (of !== path.value) return
    isMoreFailed.value = !next
    if (next) more.value = [...more.value, ...next.books]
  }
  return { answer, books, months, isLoading, failed, load, isMoreLoading, isMoreFailed, loadMore }
}
