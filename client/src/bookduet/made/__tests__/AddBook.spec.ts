import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MadeBook, ServerVoice } from '@bookorbit/types'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useAuth } from '@/features/auth/composables/useAuth'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import AddBookLink from '../AddBookLink.vue'
import MadePage from '../MadePage.vue'

vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
enableAutoUnmount(afterEach)

const voice = (id: string, language: string): ServerVoice => ({ id, name: id.toUpperCase(), language, about: 'Calm' })
const card = (id: number, title: string, format: string, language: string | null) => ({
  id,
  title,
  authors: ['Somebody'],
  files: [{ id, format, role: 'content', sizeBytes: 1 }],
  language,
  hasCover: false,
  coverVersion: '1',
})

describe('Adding a book on the website', () => {
  let library: ReturnType<typeof card>[]
  let books: MadeBook[]
  let answer: () => Response
  let isLost: boolean
  let sent: unknown[]
  let voices: ServerVoice[]

  beforeEach(async () => {
    await loadLocaleMessages('en')
    activateI18nLocale('en')
    vi.useFakeTimers()
    voices = [voice('arthur', 'en'), voice('eleanor', 'en'), voice('anna', 'ru')]
    library = [card(1, 'Dracula', 'epub', 'en'), card(2, 'Дама с собачкой', 'fb2', 'Russian'), card(3, 'Nameless', 'fb2', null)]
    books = []
    sent = []
    isLost = false
    answer = () => Response.json({ key: 'k' })
    useAuth().user.value = { id: 1 } as ReturnType<typeof useAuth>['user']['value']
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (path === '/api/v1/books/query') {
        if (isLost) return new Response(null, { status: 500 })
        const { q } = JSON.parse(String(init!.body)) as { q: string }
        return Response.json({ items: library.filter(({ title }) => title.includes(q)) })
      }
      const one = /^\/api\/v1\/books\/(\d+)$/.exec(String(path))
      if (one) {
        const found = library.find(({ id }) => id === Number(one[1]))
        return found ? Response.json({ ...found, authors: [{ id: 1, name: 'Somebody' }] }) : new Response(null, { status: 404 })
      }
      if (String(path).endsWith('/voices')) return Response.json({ voices })
      if (String(path).endsWith('/corrections')) return Response.json({ corrections: [] })
      if (!init?.method) return Response.json({ books })
      sent.push(JSON.parse(String(init.body)))
      return answer()
    })
  })
  afterEach(() => vi.useRealTimers())

  const open = async (address = '/made') => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/made', name: 'bookduet-made', component: MadePage }] })
    await router.push(address)
    const page = mount(MadePage, { global: { plugins: [router] }, attachTo: document.body })
    await settle()
    return { page, router }
  }
  const settle = async () => {
    await flushPromises()
    await vi.advanceTimersByTimeAsync(400)
    await flushPromises()
  }
  const dialog = () => document.querySelector('[role=dialog]')
  const button = (name: string, within: ParentNode = document) =>
    [...within.querySelectorAll('button')].find((one) => (one.getAttribute('aria-label') ?? one.textContent.trim()) === name)!
  const press = async (name: string, within?: ParentNode) => {
    button(name, within).click()
    await settle()
  }
  const search = async (term: string) => {
    const field = dialog()!.querySelector<HTMLInputElement>('input[type=search]')!
    field.value = term
    field.dispatchEvent(new Event('input'))
    await settle()
  }
  const radios = () => [...dialog()!.querySelectorAll<HTMLInputElement>('input[type=radio]')]
  const choose = async (at: number) => {
    radios()[at]!.click()
    await settle()
  }
  const offered = () => [...dialog()!.querySelectorAll('option')].map(({ value }) => value)

  it('finds it in the library, and has it made with the usual voice of its language', async () => {
    const { page } = await open()
    await press('Add a book')
    expect(button('Add', dialog()!).disabled).toBe(true)
    await search('Дама')
    await choose(0)
    expect(offered()).toEqual(['anna'])
    books = [{ key: 'k', title: 'Дама с собачкой', author: '', voice: 'anna', atNight: false, state: 'Waiting', chapters: [] }]
    await press('Add', dialog()!)
    expect(sent).toEqual([{ bookId: 2, voice: 'anna', atNight: false }])
    expect(dialog()).toBeNull()
    expect(page.get('[role=status]').text()).toBe('In line: Дама с собачкой')
    expect(document.activeElement).toBe(page.get('[role=status]').element)
    expect(page.findAll('li')).toHaveLength(1)
  })

  it('takes another voice, and leaves it to the night', async () => {
    const { page } = await open()
    await press('Add a book')
    await search('Dracula')
    await choose(0)
    expect(offered()).toEqual(['arthur', 'eleanor'])
    const select = dialog()!.querySelector('select')!
    select.value = 'eleanor'
    select.dispatchEvent(new Event('change'))
    await press('Only at night')
    books = [{ key: 'k', title: 'Dracula', author: '', voice: 'eleanor', atNight: false, state: 'Ready', chapters: [] }]
    await press('Add', dialog()!)
    expect(sent).toEqual([{ bookId: 1, voice: 'eleanor', atNight: true }])
    expect(page.get('[role=status]').text()).toBe('Dracula is ready already.')
  })

  it('shows those that no voice can read in grey, with the reason', async () => {
    voices = [voice('arthur', 'en')]
    library = [card(1, 'Book A', 'epub', 'ru'), card(2, 'Book B', 'pdf', 'en'), card(3, 'Book C', 'azw3', null)]
    await open()
    await press('Add a book')
    await search('Book')
    expect(radios().map(({ disabled }) => disabled)).toEqual([true, true, false])
    const says = [...dialog()!.querySelectorAll('li')].map(({ textContent }) => textContent)
    expect(says[0]).toContain("No voice of this server speaks the book's language.")
    expect(says[1]).toContain('The server can read only EPUB, FB2, AZW3 and MOBI files aloud.')
    expect(says[2]).toContain('AZW3')
  })

  it.each([
    ['locked', 'The file is protected against copying.'],
    ['damaged', "The file can't be opened."],
    ['pictures', 'The book has only pictures, and no text.'],
    ['BOOK_GONE', "That didn't work. Try again."],
  ])('says why it did not work: %s', async (errorCode, says) => {
    await open()
    await press('Add a book')
    await search('Dracula')
    await choose(0)
    answer = () => Response.json({ errorCode }, { status: 422 })
    await press('Add', dialog()!)
    expect(dialog()!.querySelector('[role=alert]')!.textContent).toBe(says)
    answer = () => Response.json({ key: 'k' })
    await press('Add', dialog()!)
    expect(dialog()).toBeNull()
  })

  it('says when nothing was found, and when the search is broken', async () => {
    await open()
    await press('Add a book')
    await search('Ulysses')
    expect(dialog()!.textContent).toContain('No book was found.')
    isLost = true
    await search('Dracula')
    expect(dialog()!.querySelector('[role=alert]')!.textContent).toBe("The search didn't work. Try again.")
  })

  it('begins with the book whose page led here, and forgets it afterwards', async () => {
    const { router } = await open('/made?book=1')
    expect(radios().map(({ checked }) => checked)).toEqual([true])
    expect(button('Add', dialog()!).disabled).toBe(false)
    await press('Cancel')
    expect(dialog()).toBeNull()
    expect(router.currentRoute.value.fullPath).toBe('/made')
    await press('Add a book')
    expect(radios()).toEqual([])
  })

  it('says when that book is gone', async () => {
    await open('/made?book=77')
    expect(dialog()!.querySelector('[role=alert]')!.textContent).toBe('This book could not be opened.')
  })

  describe('from its own page', () => {
    const link = async (book: ReturnType<typeof card>) => {
      const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/made', name: 'bookduet-made', component: MadePage }] })
      const shown = mount(AddBookLink, { props: { book: book as never }, global: { plugins: [router] } })
      await settle()
      return shown
    }

    it('leads here', async () => {
      expect((await link(library[0]!)).get('a').attributes('href')).toBe('/made?book=1')
    })

    it('is grey with the reason when no voice can read it', async () => {
      const shown = await link(card(4, 'Report', 'pdf', 'en'))
      expect(shown.get('button').attributes()).toHaveProperty('disabled')
      expect(shown.get('p').text()).toContain('only EPUB, FB2, AZW3 and MOBI')
    })

    it('is not there for an audiobook, nor on a server without voices', async () => {
      expect((await link(card(5, 'Dracula', 'm4b', 'en'))).text()).toBe('')
      voices = []
      expect((await link(library[0]!)).text()).toBe('')
    })
  })
})
