import { shallowRef, watch } from 'vue'
import { api } from '@/lib/api'

/** What the server answers at [path] now. When the path changes, a late answer to the one before is left out. */
export function useAnswer<T>(path: () => string | null) {
  const answer = shallowRef<T | null>(null)
  const isLoading = shallowRef(false)
  const failed = shallowRef<'missing' | 'broken' | null>(null)
  let asked = 0

  async function load(): Promise<void> {
    const mine = ++asked
    const at = path()
    failed.value = null
    isLoading.value = at !== null
    if (at === null) return void (answer.value = null)
    const response = await api(at).catch(() => null)
    const read = response?.ok ? ((await response.json().catch(() => null)) as T | null) : null
    if (mine !== asked) return
    answer.value = read
    failed.value = read !== null ? null : response?.status === 404 ? 'missing' : 'broken'
    isLoading.value = false
  }

  watch(path, load, { immediate: true })
  return { answer, isLoading, failed, load }
}

/** False when the server didn't take it. */
export async function send(path: string, method: 'PUT' | 'POST', body: object): Promise<boolean> {
  return (await sendOrWhy(path, method, body)).isDone
}

/** The code that the server has for what went wrong, when it says one. */
export async function sendOrWhy(path: string, method: 'PUT' | 'POST', body: object): Promise<{ isDone: boolean; error?: string }> {
  const headers = { 'Content-Type': 'application/json' }
  const response = await api(path, { method, headers, body: JSON.stringify(body) }).catch(() => null)
  if (response?.ok) return { isDone: true }
  const said = (await response?.json().catch(() => null)) as { errorCode?: string } | null | undefined
  return { isDone: false, error: said?.errorCode }
}
