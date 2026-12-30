import { computed, onScopeDispose, reactive, toValue, watch, type MaybeRefOrGetter } from 'vue'
import type { LibraryScore } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'

const KEEP = 10 * 60_000
const AT_ONCE = 200
/** The covers of a page come one after the other: they are asked for together. */
const PATIENCE = 40

interface Known {
  score: LibraryScore | null
  at: number
}

/** By the reader and the book, as others may count other sites. */
const known = reactive(new Map<string, Known>())
const wanted = new Map<string, number>()
let timer: ReturnType<typeof setTimeout> | null = null

async function ask(userId: number, ids: number[]): Promise<void> {
  const body = JSON.stringify({ bookIds: ids })
  const headers = { 'Content-Type': 'application/json' }
  const response = await api('/api/v1/bookduet/website/scores', { method: 'POST', headers, body }).catch(() => null)
  if (!response?.ok) return
  const scores = new Map(((await response.json()) as LibraryScore[]).map((score) => [score.bookId, score]))
  const at = Date.now()
  for (const id of ids) known.set(`${userId}|${id}`, { score: scores.get(id) ?? null, at })
}

function askSoon(userId: number): void {
  timer ??= setTimeout(() => {
    timer = null
    const ids = [...wanted.values()]
    wanted.clear()
    for (let from = 0; from < ids.length; from += AT_ONCE) void ask(userId, ids.slice(from, from + AT_ONCE))
  }, PATIENCE)
}

/** What readers think of a book of the library. Undefined until the server said it, null when nobody rated it. */
export function useLibraryScore(bookId: MaybeRefOrGetter<number>, isWanted: MaybeRefOrGetter<boolean>) {
  const { user } = useAuth()
  const key = computed(() => `${user.value?.id}|${toValue(bookId)}`)
  let mine = ''

  watch(
    [key, () => toValue(isWanted)],
    ([now, isAsked]) => {
      wanted.delete(mine)
      if (!isAsked || !user.value || Date.now() - (known.get(now)?.at ?? 0) < KEEP) return
      mine = now
      wanted.set(now, toValue(bookId))
      askSoon(user.value.id)
    },
    { immediate: true },
  )
  // One that scrolled by before anybody asked.
  onScopeDispose(() => wanted.delete(mine))
  return computed(() => known.get(key.value)?.score)
}

/** Other sites count now. */
export function forgetLibraryScores(): void {
  known.clear()
}
