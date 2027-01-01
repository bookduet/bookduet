import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MadeBook } from '@bookorbit/types'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useAuth } from '@/features/auth/composables/useAuth'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { registerAudioFocusOwner, releaseAudioFocusOwner, requestAudioFocus } from '@/lib/audio-focus'
import MadePage from '../MadePage.vue'
import { further } from '../places'

vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
enableAutoUnmount(afterEach)

describe('Listening on the website', () => {
  const text = [['One.', 'Two.', 'Three.'], [], ['Four.', 'Five.']]
  const book: MadeBook = {
    key: 'a/b',
    title: 'Dracula',
    author: 'Bram Stoker',
    voice: 'arthur',
    atNight: false,
    state: 'Ready',
    chapters: text.map(({ length }, at) => ({ ...(at === 0 ? { title: 'The Castle' } : {}), sentences: length, made: length })),
  }
  let books: MadeBook[]
  let said: unknown[]
  let broken: string | null
  let audio: { onended: () => void; onpause: () => void; onplay: () => void; paused: boolean; pause: () => void }
  /** What was heard, by the text of its sentence. */
  let heard: string[]

  beforeEach(async () => {
    await loadLocaleMessages('en')
    activateI18nLocale('en')
    localStorage.clear()
    books = [book]
    said = []
    heard = []
    broken = null
    const urls = new Map<string, string>()
    vi.stubGlobal(
      'Audio',
      class {
        src = ''
        paused = true
        ended = false
        onended = () => {}
        onpause = () => {}
        onplay = () => {}
        play = async () => {
          if (this.paused) heard.push(urls.get(this.src) ?? 'nothing')
          this.paused = false
        }
        pause = () => {
          this.paused = true
          // The browser tells of it a moment later.
          queueMicrotask(() => this.onpause())
        }
        removeAttribute = () => (this.src = '')
        constructor() {
          audio = this as unknown as typeof audio
        }
      },
    )
    const sounds = new WeakMap<Blob, string>()
    const createObjectURL = (blob: Blob) => {
      const url = `blob:${urls.size}`
      urls.set(url, sounds.get(blob)!)
      return url
    }
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL, revokeObjectURL: () => undefined }))
    useAuth().user.value = { id: 1 } as ReturnType<typeof useAuth>['user']['value']
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (broken && String(path).includes(broken)) return new Response(null, { status: 503 })
      const chapter = /made\/a%2Fb\/chapters\/(\d)$/.exec(String(path))
      if (chapter) return Response.json({ book: 'dracula', sentences: text[Number(chapter[1])], paragraphs: [text[Number(chapter[1])].length] })
      if (path === '/api/v1/bookduet/voices/arthur/say') {
        const asked = JSON.parse(String(init!.body)) as { text: string }
        said.push(asked)
        const blob = new Blob()
        sounds.set(blob, asked.text)
        return { ok: true, blob: async () => blob } as Response
      }
      if (String(path).endsWith('/voices')) return Response.json({ voices: [] })
      if (String(path).endsWith('/corrections')) return Response.json({ corrections: [] })
      if (init?.method === 'DELETE') return new Response(null, { status: 204 })
      return Response.json({ books })
    })
  })
  afterEach(() => vi.unstubAllGlobals())

  const open = async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/made', component: MadePage }] })
    await router.push('/made')
    const page = mount(MadePage, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
    return page
  }
  type Page = Awaited<ReturnType<typeof open>>
  const press = async (page: Page, name: string) => {
    await page.get(`[aria-label="${name}"]`).trigger('click')
    await flushPromises()
  }
  const bar = (page: Page) => page.find('section[aria-label="Listening to Dracula"]')
  const shown = (page: Page) => bar(page).findAll('p')[1]!.text()
  const ends = async () => {
    audio.paused = true
    audio.onended()
    await flushPromises()
  }

  it('reads one sentence after the other, with two fetched ahead, over a chapter without any', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    expect(heard).toEqual(['One.'])
    expect(shown(page)).toBe('One.')
    expect(said).toEqual(text[0].map((text, at, paragraph) => ({ text, book: 'dracula', paragraph, at })))
    await ends()
    await ends()
    await ends()
    expect(heard).toEqual(['One.', 'Two.', 'Three.', 'Four.'])
    expect(shown(page)).toBe('Four.')
    expect(bar(page).get('select').element.value).toBe('2')
    expect(said).toHaveLength(5)
  })

  it('ends with the book, and begins at the front again', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await bar(page).get('select').setValue('2')
    await flushPromises()
    await ends()
    await ends()
    expect(heard).toEqual(['One.', 'Four.', 'Five.'])
    expect(shown(page)).toBe('One.')
    await press(page, 'Go on')
    expect(heard.at(-1)).toBe('One.')
  })

  it('pauses, and goes back and forward', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await press(page, 'The next sentence')
    await press(page, 'Pause')
    expect(audio.paused).toBe(true)
    await press(page, 'The sentence before')
    expect(shown(page)).toBe('One.')
    expect(heard).toEqual(['One.', 'Two.'])
    await press(page, 'The sentence before')
    await press(page, 'Go on')
    expect(heard).toEqual(['One.', 'Two.', 'One.'])
  })

  it('goes on where the reader stopped, and gives the focus back', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await ends()
    await press(page, 'Stop listening')
    expect(bar(page).exists()).toBe(false)
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Listen to Dracula')
    await press(page, 'Listen to Dracula')
    expect(heard).toEqual(['One.', 'Two.', 'Two.'])
  })

  it('does not speak when it was paused before the sound came', async () => {
    const page = await open()
    const usual = vi.mocked(api).getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((done) => (release = done))
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (String(path).endsWith('/say')) await held
      return usual(path, init)
    })
    await press(page, 'Listen to Dracula')
    await press(page, 'Pause')
    release()
    await flushPromises()
    expect(heard).toEqual([])
    await press(page, 'Go on')
    expect(heard).toEqual(['One.'])
  })

  it('says when it cannot be heard, and tries again', async () => {
    const page = await open()
    broken = '/say'
    await press(page, 'Listen to Dracula')
    expect(bar(page).get('[role=alert]').text()).toBe("This can't be heard now. Try again.")
    broken = null
    await press(page, 'Go on')
    expect(bar(page).find('[role=alert]').exists()).toBe(false)
    expect(heard).toEqual(['One.'])
    broken = '/chapters/2'
    await bar(page).get('select').setValue('2')
    await flushPromises()
    expect(bar(page).find('[role=alert]').exists()).toBe(true)
  })

  it('stops what else the website plays, stops for it, and stops when the page is left', async () => {
    const pauseOther = vi.fn<() => void>()
    registerAudioFocusOwner('tts', pauseOther)
    const page = await open()
    await press(page, 'Listen to Dracula')
    expect(pauseOther).toHaveBeenCalled()
    requestAudioFocus('tts')
    await flushPromises()
    expect(bar(page).find('[aria-label="Go on"]').exists()).toBe(true)
    releaseAudioFocusOwner('tts')
    await press(page, 'Go on')
    expect(audio.paused).toBe(false)
    page.unmount()
    expect(audio.paused).toBe(true)
  })

  it('begins the first sentence anew when there is none before it', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await press(page, 'The sentence before')
    expect(heard).toEqual(['One.', 'One.'])
    expect(bar(page).find('[aria-label="Pause"]').exists()).toBe(true)
  })

  it('follows the buttons of the browser', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    audio.pause()
    await flushPromises()
    expect(bar(page).find('[aria-label="Go on"]').exists()).toBe(true)
    audio.paused = false
    audio.onplay()
    await flushPromises()
    expect(bar(page).find('[aria-label="Pause"]').exists()).toBe(true)
  })

  it('says the chosen chapter when the browser goes on with an old sentence', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await press(page, 'Pause')
    await bar(page).get('select').setValue('2')
    await flushPromises()
    audio.paused = false
    audio.onplay()
    expect(audio.paused).toBe(true)
    audio.onended()
    await flushPromises()
    expect(heard).toEqual(['One.', 'Four.'])
    expect(shown(page)).toBe('Four.')
  })

  it('ends when the sound is taken away', async () => {
    const page = await open()
    await press(page, 'Listen to Dracula')
    await press(page, 'Take away Dracula')
    books = []
    const sure = [...document.querySelectorAll<HTMLButtonElement>('[role=dialog] button')].find((one) => one.textContent.trim() === 'Take away')!
    sure.click()
    await flushPromises()
    expect(bar(page).exists()).toBe(false)
  })

  it('finds places over chapters that have no sentences', () => {
    const counts = [0, 2, 0, 1]
    expect(further(counts, { chapter: 0, sentence: 0 }, 0)).toEqual({ chapter: 1, sentence: 0 })
    expect(further(counts, { chapter: 1, sentence: 1 }, 1)).toEqual({ chapter: 3, sentence: 0 })
    expect(further(counts, { chapter: 3, sentence: 0 }, -1)).toEqual({ chapter: 1, sentence: 1 })
    expect(further(counts, { chapter: 1, sentence: 0 }, -1)).toEqual({ chapter: 1, sentence: 0 })
    expect(further(counts, { chapter: 3, sentence: 0 }, 1)).toBeNull()
    expect(further([0, 0], { chapter: 0, sentence: 0 }, 0)).toBeNull()
  })
})
