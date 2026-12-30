import { flushPromises, mount } from '@vue/test-utils'
import { vi } from 'vitest'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import type { ShownBook } from '@bookorbit/types'
import { api } from '@/lib/api'

export const shown = (key: string, title: string, more: Partial<ShownBook> = {}): ShownBook => ({
  key,
  title,
  author: `Author of ${title}`,
  genres: [],
  ...more,
})

/** What was asked and sent, and what is answered. A path without its question mark answers whatever is asked. */
export function serverWith(answers: Record<string, unknown>) {
  const asked: string[] = []
  const sent: { path: string; method: string; body: unknown }[] = []
  const all: Record<string, unknown> = { choice: { showsRatings: true, country: 'GB' }, ...answers }
  vi.mocked(api).mockImplementation((path, init) => {
    const [at = '', query] = String(path)
      .replace('/api/v1/bookduet/', '')
      .replace(/^website\//, '')
      .split('?')
    if (init?.method && init.method !== 'GET') {
      sent.push({ path: at, method: init.method, body: JSON.parse(String(init.body)) })
    } else asked.push(query ? `${at}?${query}` : at)
    const answer = all[query ? `${at}?${query}` : at] ?? all[at]
    if (answer === undefined) return Promise.resolve(new Response(null, { status: 404 }))
    return Promise.resolve(typeof answer === 'number' ? new Response(null, { status: answer }) : Response.json(answer))
  })
  return { asked, sent, all }
}

const Other = { template: '<p>Another page</p>' }

export async function openAt(path: string) {
  const { routes } = await import('@/router')
  const every = routes.flatMap((route) => [route, ...(route.children ?? [])])
  const ours = every.filter(({ path }) => path.startsWith('/discover'))
  const others = ['book-detail'].map((name) => ({ path: '/book/:bookId', name, component: Other }))
  const router = createRouter({ history: createMemoryHistory(), routes: [...ours, ...others] })
  await router.push(path)
  const page = mount(RouterView, { global: { plugins: [router] } })
  await vi.dynamicImportSettled()
  await flushPromises()
  return { page, router }
}
