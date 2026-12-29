import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Drops } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { useAuth } from '@/features/auth/composables/useAuth'
import DropPage from '../DropPage.vue'
import { useDropQuestions } from '../useDrops'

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
  waiting: more.questions?.length ?? 0,
  problems: [],
  recent: [],
  ...more,
})

describe('The page of the drop folder', () => {
  let answers: Drops
  let status: number
  const { user } = useAuth()
  const signIn = (id: number, isSuperuser: boolean) => (user.value = { id, isSuperuser } as typeof user.value)
  const sent: { path: string; body: unknown }[] = []

  beforeEach(() => {
    sent.length = 0
    failure.mockClear()
    status = 204
    signIn(1, true)
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (!init?.method) return Response.json(answers)
      sent.push({ path: String(path), body: JSON.parse(String(init.body)) })
      return status === 204 ? new Response(null, { status }) : Response.json({ errorCode: 'LIBRARY_BUSY' }, { status })
    })
  })

  const open = async (drops: Drops, isAttached = false) => {
    answers = drops
    const page = mount(DropPage, {
      global: { stubs: { PageTitleRow: true, RouterLink: RouterLinkStub } },
      ...(isAttached && { attachTo: document.body }),
    })
    await flushPromises()
    return page
  }

  it('says where to put books, and what became of each', async () => {
    const page = await open(
      state({
        problems: [report(2, 'locked', { bookId: null }), report(3, 'failed', { bookId: null, why: 'unreadable' })],
        recent: [report(1, 'joined')],
      }),
    )
    expect(page.text()).toContain('/data/drop')
    expect(page.text()).toContain('finds its place in Family')
    const rows = page.findAll('[data-testid="drop-report"]').map((row) => row.text())
    expect(rows[0]).toContain('Encrypted by the shop')
    expect(rows[1]).toContain("tried again. The server isn't allowed to read or move it.")
    expect(rows[2]).toContain('Added to its book')
    expect(page.findAllComponents(RouterLinkStub).map((link) => link.props('to'))).toEqual([{ name: 'book-detail', params: { bookId: 1 } }])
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

  const question = (id: number, title: string) => ({ id, dropped: book(id * 10, title, ['m4b']), other: book(id * 10 + 1, title, ['fb2']) })

  it('sends that two are different, names each button by its book, and goes on at the next question', async () => {
    const page = await open(state({ questions: [question(7, 'Emma'), question(8, 'Persuasion')] }), true)
    const [, different] = page.findAll('[data-testid="drop-question"] button')
    expect(different.attributes('aria-label')).toBe('Different books: Emma')
    ;(different.element as HTMLElement).focus()
    answers = state({ questions: [question(8, 'Persuasion')] })
    await different.trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ path: '/api/v1/bookduet/drops/questions/7', body: { same: false } }])
    expect(page.get('[role="status"]').text()).toBe('Emma stays a book of its own.')
    expect(document.activeElement).toBe(page.get('[data-testid="drop-question"]').element)

    // Whoever is elsewhere by the time it is done stays there.
    const link = document.createElement('button')
    document.body.append(link)
    answers = state()
    void page.findAll('[data-testid="drop-question"] button')[0].trigger('click')
    link.focus()
    await flushPromises()
    expect(document.activeElement).toBe(link)
    link.remove()
    page.unmount()
  })

  it('shows the library that is still chosen when another could not be', async () => {
    const libraries = [
      { id: 1, name: 'Family' },
      { id: 2, name: 'Second' },
    ]
    const page = await open(state({ libraries }))
    status = 409
    await page.find('select').setValue('2')
    await flushPromises()
    expect(page.find('select').element.value).toBe('1')
  })

  it('says what a library needs when there is none', async () => {
    const page = await open(state({ problem: 'library', library: null, libraries: [] }))
    expect(page.find('[role="alert"]').text()).toContain('It must keep a folder for each book')
    expect(page.find('select').exists()).toBe(false)
  })

  it('shows nothing of it to whoever signs in next, and says when it cannot be loaded', async () => {
    const page = await open(state({ recent: [report(1, 'joined')] }))
    expect(page.text()).toContain('/data/drop')
    signIn(2, false)
    await flushPromises()
    expect(page.text()).not.toContain('/data/drop')
    signIn(1, true)
    vi.mocked(api).mockResolvedValue(new Response(null, { status: 500 }))
    const again = mount(DropPage, { global: { stubs: { PageTitleRow: true, RouterLink: RouterLinkStub } } })
    await flushPromises()
    expect(again.find('[role="alert"]').text()).toBe("What was dropped couldn't be loaded.")
  })

  it('counts the questions for the owner alone, and asks for nobody else', async () => {
    answers = state({ questions: [question(7, 'Emma')], waiting: 60 })
    const counting = async () => {
      let count: { value: number | null } = { value: null }
      const Counter = defineComponent({
        setup() {
          count = useDropQuestions()
          return () => h('i')
        },
      })
      mount(Counter)
      await flushPromises()
      return count.value
    }
    expect(await counting()).toBe(60)
    signIn(2, false)
    vi.mocked(api).mockClear()
    expect(await counting()).toBeNull()
    expect(api).not.toHaveBeenCalled()
  })

  it('speaks Russian, and English to those we have no texts for', async () => {
    await loadLocaleMessages('ru')
    await loadLocaleMessages('fr')
    activateI18nLocale('ru')
    const page = await open(state({ questions: [question(7, 'Emma')], waiting: 21 }))
    expect(page.text()).toContain('Складывайте сюда книги')
    expect(page.text()).toContain('Это одни и те же книги?')
    activateI18nLocale('fr')
    expect((await open(state())).text()).toContain('Put books and audiobooks')
    activateI18nLocale('en')
  })
})
