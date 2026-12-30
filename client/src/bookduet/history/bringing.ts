import type { CameHistory, HistoryColumns, HistoryFault, HistoryProfile } from '@bookorbit/types'
import { api } from '@/lib/api'

/** What came of it, or why it can't be read. "server" when the server had no answer. */
export type Brought<T> = { came: T } | { why: HistoryFault | 'server' }

const HISTORY = '/api/v1/bookduet/history'
const FAULTS: readonly string[] = ['not-a-history', 'empty', 'damaged', 'too-large', 'unreachable', 'wrong-key'] satisfies HistoryFault[]

async function brought<T>(asking: Promise<Response>): Promise<Brought<T>> {
  const response = await asking.catch(() => null)
  // A proxy before the server may refuse a large file by itself.
  if (response?.status === 413) return { why: 'too-large' }
  const said: unknown = await response?.json().catch(() => null)
  if (response?.ok && said) return { came: said as T }
  const why = (said as { errorCode?: string } | null | undefined)?.errorCode
  return { why: FAULTS.includes(why ?? '') ? (why as HistoryFault) : 'server' }
}

/** Sends a file. The columns are for a table that the server didn't know by itself. */
export function bringFile(file: File, columns?: HistoryColumns): Promise<Brought<CameHistory>> {
  const body = new FormData()
  body.set('file', file)
  const said = Object.entries(columns ?? {}).filter(([, value]) => value !== null)
  const query = said.length ? `?${new URLSearchParams(said.map(([name, value]) => [name, String(value)]))}` : ''
  return brought(api(`${HISTORY}/files${query}`, { method: 'POST', body }))
}

/** Null when nobody has this name there. */
export async function findProfile(site: string, name: string): Promise<Brought<HistoryProfile | null>> {
  const asking = api(`${HISTORY}/accounts/${site}?${new URLSearchParams({ name })}`)
  const isNobody = (await asking.catch(() => null))?.status === 404
  return isNobody ? { came: null } : brought<HistoryProfile>(asking)
}

export function bringAccount(site: string, profile: { id?: string; name: string }): Promise<Brought<CameHistory>> {
  const headers = { 'Content-Type': 'application/json' }
  return brought(api(`${HISTORY}/accounts/${site}`, { method: 'POST', headers, body: JSON.stringify(profile) }))
}
