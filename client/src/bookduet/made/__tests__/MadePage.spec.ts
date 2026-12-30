import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MadeBook, ServerVoice, WordCorrection } from '@bookorbit/types'
import { createMemoryHistory, createRouter } from 'vue-router'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'
import MadePage from '../MadePage.vue'
import { useHasMadeBooks } from '../useMadeBooks'

const { failure } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>() }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))
enableAutoUnmount(afterEach)

const book = (title: string, state: MadeBook['state'], made: number[], more: Partial<MadeBook> = {}): MadeBook => ({
  key: title.toLowerCase().replace(' ', '/'),
  title,
  author: 'Dan Simmons',
  voice: 'anna',
  atNight: false,
  state,
  chapters: made.map((count) => ({ sentences: 10, made: count })),
  ...more,
})

describe('Books that are made with a voice', () => {
  let books: MadeBook[]
  let words: WordCorrection[]
  let voices: ServerVoice[]
  let isBroken: boolean
  let sent: string[]
  const { user } = useAuth()

  beforeEach(() => {
    vi.useFakeTimers()
    isBroken = false
    words = []
    voices = [{ id: 'anna', name: 'Анна', language: 'ru', about: 'Calm' }]
    sent = []
    failure.mockClear()
    user.value = { id: 1 } as typeof user.value
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (isBroken) return new Response(null, { status: 500 })
      if (String(path).endsWith('/voices')) return Response.json({ voices })
      if (!init?.method) return Response.json(String(path).endsWith('/corrections') ? { corrections: words } : { books })
      sent.push(`${init.method} ${String(path).split('/bookduet/')[1]}`)
      return new Response(null, { status: 204 })
    })
  })
  afterEach(() => vi.useRealTimers())

  const open = async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/made', component: MadePage }] })
    await router.push('/made')
    const page = mount(MadePage, { global: { plugins: [router], stubs: { PageTitleRow: true } }, attachTo: document.body })
    await flushPromises()
    return page
  }
  type Page = Awaited<ReturnType<typeof open>>
  const says = (page: Page) => page.findAll('li').map((row) => row.findAll('p').at(-1)?.text())
  const press = async (name: string) => {
    const found = [...document.querySelectorAll('button')].find((one) => (one.getAttribute('aria-label') ?? one.textContent.trim()) === name)
    if (!found) throw new Error(`There is no "${name}"`)
    found.click()
    await flushPromises()
  }

  it('says how far each is', async () => {
    books = [
      book('Hyperion', 'Making', [10, 5, 0]),
      book('At Night', 'Waiting', [0], { atNight: true }),
      book('Endymion', 'Waiting', [0], { isNext: true }),
      book('Ilium', 'Waiting', [0]),
      book('Olympos', 'Stopped', [9, 10, 10, 10, 10, 10, 10, 10, 10, 10]),
      book('The Terror', 'Ready', [10], { voice: 'arthur' }),
    ]
    const page = await open()
    expect(says(page)).toEqual(['Chapter 2 of 3', 'Waits for the night', 'Next', 'Waiting for its turn', 'Stopped at 99%', 'Ready'])
    expect(page.get('[role=progressbar]').attributes('aria-valuenow')).toBe('50')
    expect(page.findAll('li').map((row) => row.findAll('button').map((one) => one.text()))).toEqual([
      ['Stop'],
      ['Stop', 'Take away'],
      ['Stop', 'Take away'],
      ['Stop', 'Take away'],
      ['Go on', 'Take away'],
      ['Listen', 'Take away'],
    ])
    expect(page.findAll('li')[0]!.text()).toContain('Анна')
    expect(page.findAll('li')[5]!.text()).toContain('Arthur')
  })

  it('stops one, and goes on with another', async () => {
    books = [book('Hyperion', 'Making', [1]), book('Olympos', 'Stopped', [1])]
    await open()
    await press('Stop Hyperion')
    await press('Go on with Olympos')
    expect(sent).toEqual(['POST made/hyperion/stop', 'POST made/olympos/go'])
  })

  it('shows how far one is that goes on at night', async () => {
    books = [book('At Night', 'Waiting', [6], { atNight: true })]
    const page = await open()
    expect(page.get('[role=progressbar]').attributes('aria-valuenow')).toBe('60')
    await press('Stop At Night')
    expect(sent).toEqual(['POST made/at%2Fnight/stop'])
  })

  it('says what was done, and keeps the focus', async () => {
    books = [book('Hyperion', 'Making', [1])]
    const page = await open()
    const button = page.get<HTMLButtonElement>('li button')
    button.element.focus()
    books = [book('Hyperion', 'Stopped', [1])]
    await press('Stop Hyperion')
    expect(page.get('[role=status]').text()).toBe('Stopped: Hyperion')
    expect(document.activeElement).toBe(page.get('[aria-label="Go on with Hyperion"]').element)
    const take = page.get<HTMLButtonElement>('[aria-label="Take away Hyperion"]').element
    take.focus()
    await press('Take away Hyperion')
    await press('Cancel')
    await vi.advanceTimersByTimeAsync(100)
    expect(document.activeElement).toBe(take)
    await press('Take away Hyperion')
    books = []
    await press('Take away')
    await vi.advanceTimersByTimeAsync(100)
    expect(page.get('[role=status]').text()).toBe('The sound of Hyperion is gone.')
    expect(document.activeElement).toBe(page.get('[role=status]').element)
  })

  it('asks before the sound goes', async () => {
    books = [book('The Terror', 'Ready', [10])]
    const page = await open()
    await press('Take away The Terror')
    expect(document.body.textContent).toContain('Take away the sound of The Terror?')
    await press('Cancel')
    expect(sent).toEqual([])
    await press('Take away The Terror')
    books = []
    await press('Take away')
    expect(sent).toEqual(['DELETE made/the%2Fterror'])
    expect(page.text()).toContain('No book is being made')
    expect(document.body.textContent).not.toContain('Take away the sound')
  })

  it('keeps up with the server', async () => {
    books = [book('Hyperion', 'Making', [1])]
    const page = await open()
    books = [book('Hyperion', 'Ready', [10])]
    await vi.advanceTimersByTimeAsync(5_000)
    expect(says(page)).toEqual(['Ready'])
  })

  it('does not bring back what was taken away with an answer that comes late', async () => {
    books = [book('The Terror', 'Ready', [10])]
    const page = await open()
    let release = () => {}
    const late = new Promise<void>((done) => (release = done))
    const before = Response.json({ books })
    vi.mocked(api).mockImplementationOnce(async () => {
      await late
      return before
    })
    await vi.advanceTimersByTimeAsync(5_000)
    await press('Take away The Terror')
    books = []
    await press('Take away')
    release()
    await flushPromises()
    expect(page.findAll('li')).toEqual([])
  })

  it('shows answers that take longer than the time between two questions', async () => {
    books = [book('Hyperion', 'Making', [1])]
    const usual = vi.mocked(api).getMockImplementation()!
    vi.mocked(api).mockImplementation(async (...asked) => {
      const answer = await usual(...asked)
      await new Promise((done) => setTimeout(done, 8_000))
      return answer
    })
    const page = await open()
    await vi.advanceTimersByTimeAsync(8_000)
    expect(says(page)).toEqual(['Chapter 1 of 1'])
  })

  it('says when something did not work, and keeps showing the books', async () => {
    books = [book('Hyperion', 'Making', [1])]
    const page = await open()
    isBroken = true
    await press('Stop Hyperion')
    expect(failure).toHaveBeenCalledWith("That didn't work. Try again.")
    expect(page.get('[role=alert]').text()).toBe('The books could not be loaded.')
    expect(page.text()).toContain('Hyperion')
  })

  it('is in the sidebar for those who have such books, and for nobody after them', async () => {
    books = [book('Hyperion', 'Ready', [10])]
    voices = []
    let has!: ReturnType<typeof useHasMadeBooks>
    mount({ setup: () => ((has = useHasMadeBooks()), () => null) })
    await flushPromises()
    expect(has.value).toBe(true)
    user.value = { id: 2 } as typeof user.value
    expect(has.value).toBe(false)
  })

  it('is there too for those who only corrected a word', async () => {
    books = []
    voices = []
    words = [{ id: 1, word: 'замок', said: 'за\u0301мок' }]
    user.value = { id: 3 } as typeof user.value
    let has!: ReturnType<typeof useHasMadeBooks>
    mount({ setup: () => ((has = useHasMadeBooks()), () => null) })
    await flushPromises()
    expect(has.value).toBe(true)
  })

  it('is there as soon as the server has voices, and says so when it has none', async () => {
    books = []
    user.value = { id: 4 } as typeof user.value
    let has!: ReturnType<typeof useHasMadeBooks>
    mount({ setup: () => ((has = useHasMadeBooks()), () => null) })
    await flushPromises()
    expect(has.value).toBe(true)
    voices = []
    const page = await open()
    expect(has.value).toBe(false)
    expect(page.text()).toContain('This server offers no voices')
  })

  it('says when the voices do not answer', async () => {
    books = []
    user.value = { id: 5 } as typeof user.value
    const usual = vi.mocked(api).getMockImplementation()!
    vi.mocked(api).mockImplementation(async (path, init) =>
      String(path).endsWith('/voices') ? new Response(null, { status: 503 }) : usual(path, init),
    )
    const page = await open()
    expect(page.text()).toContain("The voices don't answer now.")
  })

  it('lists the words that the reader corrected, and takes one away', async () => {
    books = []
    words = [
      { id: 1, word: 'белеве', said: 'Белёве', book: 'k1', title: 'Дама с собачкой' },
      { id: 2, word: 'hermione', said: 'her my oh nee' },
      { id: 3, word: 'замок', said: 'за\u0301мок', book: 'k2' },
    ]
    const page = await open()
    expect(page.findAll('li').map((row) => row.findAll('p').map((one) => one.text()))).toEqual([
      ['белеве →is said Белёве', 'Дама с собачкой'],
      ['hermione →is said her my oh nee', 'All your books'],
      ['замок →is said за\u0301мок', 'One book'],
    ])
    words = words.slice(1)
    await press('Take away the correction of белеве: Дама с собачкой')
    expect(sent).toEqual(['DELETE voices/corrections/1'])
    expect(page.findAll('li')).toHaveLength(2)
    expect(document.activeElement?.textContent).toBe('The correction of белеве is gone.')
    isBroken = true
    await press('Take away the correction of замок: One book')
    expect(failure).toHaveBeenCalledWith("That didn't work. Try again.")
    expect(page.findAll('li')).toHaveLength(2)
  })

  it('keeps the focus when the last corrected word goes', async () => {
    books = []
    words = [{ id: 2, word: 'hermione', said: 'her my oh nee' }]
    const page = await open()
    words = []
    await press('Take away the correction of hermione: All your books')
    expect(page.findAll('li')).toEqual([])
    expect(document.activeElement?.textContent).toBe('The correction of hermione is gone.')
  })

  it('says when the corrections could not be loaded, and asks again', async () => {
    books = [book('Hyperion', 'Ready', [10])]
    words = [{ id: 2, word: 'hermione', said: 'her my oh nee' }]
    // Whom nothing has been loaded for yet.
    user.value = { id: 4 } as typeof user.value
    const usual = vi.mocked(api).getMockImplementation()!
    let isLost = true
    vi.mocked(api).mockImplementation(async (path, init) =>
      isLost && !init?.method && String(path).endsWith('/corrections') ? new Response(null, { status: 500 }) : usual(path, init),
    )
    const page = await open()
    expect(page.findAll('[role=alert]').map((one) => one.text())).toEqual(['Your corrections could not be loaded.'])
    isLost = false
    await vi.advanceTimersByTimeAsync(30_000)
    expect(page.findAll('[role=alert]')).toEqual([])
    expect(page.text()).toContain('her my oh nee')
    isLost = true
    await press('Take away the correction of hermione: All your books')
    expect(sent).toEqual(['DELETE voices/corrections/2'])
    expect(page.get('[role=alert]').text()).toBe('Your corrections could not be loaded.')
  })

  it('speaks Russian', async () => {
    await loadLocaleMessages('ru')
    activateI18nLocale('ru')
    books = [book('Гиперион', 'Making', [10, 5]), book('Олимп', 'Stopped', [5])]
    words = [{ id: 3, word: 'замок', said: 'за\u0301мок' }]
    const page = await open()
    expect(says(page)).toEqual(['Глава 2 из 2', expect.stringMatching(/^Остановлена на 50\s%$/), 'Все ваши книги'])
    await press('Убрать исправление слова замок: Все ваши книги')
    expect(document.activeElement?.textContent).toBe('Исправление слова замок убрано.')
    expect(page.html()).not.toContain('bookduet.')
    activateI18nLocale('en')
  })
})
