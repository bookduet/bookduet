import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MadeBook, WordsToCheck } from '@bookorbit/types'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'
import MadePage from '../MadePage.vue'
import WordsPage from '../WordsPage.vue'

const { failure } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>() }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))
enableAutoUnmount(afterEach)

const A = '\u0301'
const word = (sentence: number, more: Partial<WordsToCheck['words'][number]> = {}): WordsToCheck['words'][number] => ({
  chapter: 0,
  sentence,
  text: 'Она выпила воды.',
  at: 11,
  word: 'воды',
  readings: [`во${A}ды`, `воды${A}`],
  ...more,
})

describe('The words that a reader may check', () => {
  let words: WordsToCheck
  let books: MadeBook[]
  let broken: string | null
  let sent: [string, unknown][]
  let played: string[]
  const { user } = useAuth()

  beforeEach(() => {
    const book = {
      key: 'lady/1',
      title: 'Дама с собачкой',
      author: 'Чехов',
      voice: 'anna',
      atNight: false,
      state: 'Ready',
      chapters: [],
      hasWords: true,
    }
    books = [book as MadeBook]
    words = { book: 'дама с собачкой', settled: 21, words: [word(4), word(9, { said: `воды${A}` })] }
    broken = null
    sent = []
    played = []
    failure.mockClear()
    user.value = { id: 1 } as typeof user.value
    vi.stubGlobal(
      'Audio',
      class {
        src = ''
        pause = () => undefined
        play = () => Promise.resolve(void played.push(this.src))
      },
    )
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: () => 'blob:sound', revokeObjectURL: () => undefined }))
    vi.mocked(api).mockImplementation(async (path, init) => {
      const at = String(path)
      if (broken && at.endsWith(broken) && (broken !== '/words' || init?.method === 'PUT')) return new Response(null, { status: 500 })
      if (init?.method) sent.push([`${init.method} ${at.split('/bookduet/')[1]}`, JSON.parse(String(init.body))])
      if (at.endsWith('/say')) return new Response('sound')
      if (init?.method) return new Response(null, { status: 204 })
      if (at.endsWith('/words')) return Response.json(words)
      if (at.endsWith('/voices')) return Response.json({ voices: [] })
      return Response.json(at.endsWith('/corrections') ? { corrections: [] } : { books })
    })
  })
  afterEach(() => vi.unstubAllGlobals())

  const open = async (path: string, component: typeof MadePage | typeof WordsPage = WordsPage) => {
    const routes = [
      { path: '/made', name: 'bookduet-made', component: MadePage },
      { path: '/made/:key/words', name: 'bookduet-words', component: WordsPage },
    ]
    const router = createRouter({ history: createMemoryHistory(), routes })
    await router.push(path)
    const page = mount(component, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
    return page
  }
  type Page = Awaited<ReturnType<typeof open>>
  const readings = (page: Page, row: number) => page.findAll('li')[row]!.findAll('button')
  const pressed = (page: Page, row: number) => readings(page, row).map((one) => one.attributes('aria-pressed'))

  it('are reached from the book', async () => {
    const page = await open('/made', MadePage)
    expect(page.get('[aria-label="Words to check in Дама с собачкой"]').attributes('href')).toBe('/made/lady%2F1/words')
  })

  it('stand in their sentences, each with both readings, and the one that was chosen', async () => {
    const page = await open('/made/lady%2F1/words')
    expect(page.get('h2').text()).toBe('Дама с собачкой')
    expect(page.text()).toContain('21 of them were settled')
    expect(page.findAll('li')[0]!.get('p').text()).toBe('Она выпила воды.')
    expect(page.findAll('li')[0]!.get('b').text()).toBe('воды')
    expect(readings(page, 0).map((one) => one.text())).toEqual([`во${A}ды`, `воды${A}`])
    expect([pressed(page, 0), pressed(page, 1)]).toEqual([
      ['false', 'false'],
      ['false', 'true'],
    ])
  })

  it('are settled with one press, and heard', async () => {
    const page = await open('/made/lady%2F1/words')
    await readings(page, 0)[1]!.trigger('click')
    await flushPromises()
    expect(sent).toEqual([
      ['PUT made/lady%2F1/words', { chapter: 0, sentence: 4, at: 11, said: `воды${A}` }],
      ['POST voices/anna/say', { text: 'Она выпила воды.', book: 'дама с собачкой' }],
    ])
    expect(pressed(page, 0)).toEqual(['false', 'true'])
    expect(played).toEqual(['blob:sound'])

    // Only to hear it again.
    await readings(page, 0)[1]!.trigger('click')
    await flushPromises()
    expect(sent).toHaveLength(3)
    expect(played).toHaveLength(2)
  })

  it('stay as they were when it did not work', async () => {
    const page = await open('/made/lady%2F1/words')
    broken = '/words'
    await readings(page, 0)[0]!.trigger('click')
    await flushPromises()
    expect(failure).toHaveBeenCalledWith("That didn't work. Try again.")
    expect(pressed(page, 0)).toEqual(['false', 'false'])
    broken = '/say'
    await readings(page, 0)[0]!.trigger('click')
    await flushPromises()
    expect(pressed(page, 0)).toEqual(['true', 'false'])
    expect(page.get('[role=alert]').text()).toBe("This can't be heard now. Try again.")
  })

  it('come fifty at a time', async () => {
    words.words = Array.from({ length: 70 }, (_, at) => word(at))
    const page = await open('/made/lady%2F1/words')
    expect(page.findAll('li')).toHaveLength(50)
    const more = page.findAll('button').at(-1)!
    expect(more.text()).toBe('Show more (20)')
    await more.trigger('click')
    expect(page.findAll('li')).toHaveLength(70)
    expect(page.text()).not.toContain('Show more')
  })

  it('say when there are none, or no such book', async () => {
    words = { settled: 1, words: [] }
    expect((await open('/made/lady%2F1/words')).text()).toContain('1 of them was settled here by what the sentence means. None is left to check.')
    expect((await open('/made/other/words')).text()).toContain('This book is no longer made with a voice.')
  })
})
