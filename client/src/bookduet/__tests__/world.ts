import { flushPromises, mount, type DOMWrapper, type VueWrapper } from '@vue/test-utils'
import { vi } from 'vitest'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import type { ShownBook } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'

export const shown = (key: string, title: string, more: Partial<ShownBook> = {}): ShownBook => ({
  key,
  title,
  author: `Author of ${title}`,
  genres: [],
  ...more,
})

function bodyOf(body: unknown): unknown {
  if (body instanceof FormData) return Object.fromEntries(body)
  return typeof body === 'string' ? JSON.parse(body) : undefined
}

/**
 * What was asked and sent, and what is answered. A path without its question mark answers whatever is asked. What is
 * sent has the answer of its method and path, such as "PUT taste", and is taken when there is none.
 */
export function serverWith(answers: Record<string, unknown>) {
  const asked: string[] = []
  const sent: { path: string; method: string; body: unknown }[] = []
  const all: Record<string, unknown> = { choice: { showsRatings: true, country: 'GB' }, ...answers }
  vi.mocked(api).mockImplementation((path, init) => {
    const whole = String(path)
      .replace('/api/v1/bookduet/', '')
      .replace(/^website\//, '')
    const [at = ''] = whole.split('?')
    const method = init?.method ?? 'GET'
    if (method === 'GET') asked.push(whole)
    else sent.push({ path: whole, method, body: bodyOf(init?.body) })
    const answer = method === 'GET' ? (all[whole] ?? all[at]) : (all[`${method} ${at}`] ?? {})
    if (answer === undefined) return Promise.resolve(new Response(null, { status: 404 }))
    return Promise.resolve(typeof answer === 'number' ? new Response(null, { status: answer }) : Response.json(answer))
  })
  return { asked, sent, all }
}

const Other = { template: '<p>Another page</p>' }
const OTHERS = { 'book-detail': '/book/:bookId', reader: '/read/:bookId/:fileId', 'settings-maintenance': '/settings/maintenance' }

// The browser of the tests shows nothing, so it has nothing to scroll either.
Element.prototype.scrollIntoView ??= () => {}

export async function openAt(path: string) {
  const { routes } = await import('@/router')
  const every = routes.flatMap((route) => [route, ...(route.children ?? [])])
  const home = every.filter(({ name }) => name === 'dashboard').map((route) => ({ ...route, path: '/' }))
  const ours = [...home, ...every.filter(({ path }) => /^\/(discover|my-)/.test(path))]
  const others = Object.entries(OTHERS).map(([name, path]) => ({ path, name, component: Other }))
  const router = createRouter({ history: createMemoryHistory(), routes: [...ours, ...others] })
  await router.push(path)
  const page = mount(RouterView, { global: { plugins: [router] }, attachTo: document.body })
  await settled()
  return { page, router }
}

export async function settled() {
  await vi.dynamicImportSettled()
  await flushPromises()
}

export async function inEnglish() {
  localStorage.clear()
  window.dispatchEvent(new StorageEvent('storage', { storageArea: localStorage }))
  await loadLocaleMessages('en')
  activateI18nLocale('en')
}

type Within = VueWrapper | Omit<DOMWrapper<Element>, 'exists'>
export const texts = (within: Within, selector: string) => within.findAll(selector).map((one) => one.text().replace(/\s+/g, ' '))
export const choices = (within: Within, label: string) => texts(within, `select[aria-label="${label}"] option`)

/** By what it says, or by its longer name for those who don't see the page. */
export function button(within: Within, name: string) {
  const found = within.findAll('button').find((one) => one.text() === name || one.attributes('aria-label') === name)
  if (!found) throw new Error(`There is no "${name}" among ${texts(within, 'button').join(', ')}`)
  return found
}

export async function press(within: Within, name: string) {
  await button(within, name).trigger('click')
  await settled()
}

export async function pick(within: Within, label: string, value: string) {
  await within.get(`select[aria-label="${label}"]`).setValue(value)
  await settled()
}
