import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Drops } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import DropPage from '../DropPage.vue'

const { failure } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>() }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))

const book = (id: number, title: string, formats: string[]) => ({ id, title, authors: ['Terry Pratchett'], formats })
const report = (id: number, how: Drops['recent'][number]['how'], more = {}) => ({
  id,
  at: new Date().toISOString(),
  title: `Book ${id}`,
  author: 'Somebody',
  how,
  bookId: id,
  why: null,
  ...more,
})
const state = (more: Partial<Drops> = {}): Drops => ({
  path: '/data/drop',
  problem: null,
  library: { id: 1, name: 'Family' },
  libraries: [{ id: 1, name: 'Family' }],
  questions: [],
  recent: [],
  ...more,
})

describe('The page of the drop folder', () => {
  let answers: Drops
  let status: number
  const sent: { path: string; body: unknown }[] = []

  beforeEach(() => {
    sent.length = 0
    failure.mockClear()
    status = 204
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (!init?.method) return Response.json(answers)
      sent.push({ path: String(path), body: JSON.parse(String(init.body)) })
      return status === 204 ? new Response(null, { status }) : Response.json({ errorCode: 'LIBRARY_BUSY' }, { status })
    })
  })

  const open = async (drops: Drops) => {
    answers = drops
    const page = mount(DropPage, { global: { stubs: { PageTitleRow: true, RouterLink: RouterLinkStub } } })
    await flushPromises()
    return page
  }

  it('says where to put books, and what became of each', async () => {
    const page = await open(
      state({ recent: [report(1, 'joined'), report(2, 'locked', { bookId: null }), report(3, 'failed', { why: 'disk full' })] }),
    )
    expect(page.text()).toContain('/data/drop')
    expect(page.text()).toContain('finds its place in Family')
    const rows = page.findAll('[data-testid="drop-report"]').map((row) => row.text())
    expect(rows[0]).toContain('Added to its book')
    expect(rows[1]).toContain('Encrypted by the shop')
    expect(rows[2]).toContain('tried again: disk full')
    expect(page.findAllComponents(RouterLinkStub).map((link) => link.props('to'))).toEqual(
      [1, 3].map((bookId) => ({ name: 'book-detail', params: { bookId } })),
    )
    expect(page.find('select').exists()).toBe(false)
  })

  it('asks whether two books are the same, and sends the answer', async () => {
    const page = await open(
      state({ questions: [{ id: 7, dropped: book(11, 'Night Watch', ['m4b']), other: book(12, 'Night Watch (Discworld)', ['fb2']) }] }),
    )
    expect(page.text()).toContain('Is this the same book?')
    const [same, different] = page.findAll('[data-testid="drop-question"] button')
    answers = state()
    await same.trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ path: '/api/v1/bookduet/drops/questions/7', body: { same: true } }])
    expect(page.find('[data-testid="drop-question"]').exists()).toBe(false)
    expect(different.text()).toBe('Different books')
  })

  it('says so when the library is busy, and keeps the question', async () => {
    const page = await open(state({ questions: [{ id: 7, dropped: book(11, 'A', ['m4b']), other: book(12, 'A', ['fb2']) }] }))
    status = 409
    await page.findAll('[data-testid="drop-question"] button')[0].trigger('click')
    await flushPromises()
    expect(failure).toHaveBeenCalledWith('The library is busy. Try again in a few minutes.')
    expect(page.find('[data-testid="drop-question"]').exists()).toBe(true)
  })

  it('has the library chosen when there are several', async () => {
    const libraries = [
      { id: 1, name: 'Family' },
      { id: 2, name: 'Second' },
    ]
    const page = await open(state({ problem: 'library', library: null, libraries }))
    expect(page.find('[role="alert"]').text()).toBe('Choose the library that dropped books go to.')
    await page.find('select').setValue('2')
    await flushPromises()
    expect(sent).toEqual([{ path: '/api/v1/bookduet/drops/library', body: { libraryId: 2 } }])
  })

  it('speaks Russian, and English to those we have no texts for', async () => {
    await loadLocaleMessages('ru')
    await loadLocaleMessages('fr')
    activateI18nLocale('ru')
    expect((await open(state())).text()).toContain('Складывайте сюда книги')
    activateI18nLocale('fr')
    expect((await open(state())).text()).toContain('Put books and audiobooks')
    activateI18nLocale('en')
  })
})
