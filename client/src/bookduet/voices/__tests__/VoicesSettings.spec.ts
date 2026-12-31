import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { VoiceSettings, VoiceSettingsUpdate } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { registerAudioFocusOwner, releaseAudioFocusOwner } from '@/lib/audio-focus'
import VoicesSettings from '../VoicesSettings.vue'

const { failure } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>() }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))

const voice = (id: string, name: string, language: string, isUsual: boolean, isOffered = isUsual) => ({
  id,
  name,
  language,
  about: `About ${name}`,
  isUsual,
  isOffered,
})
const usual = (): VoiceSettings => ({
  isSetUp: true,
  isOn: true,
  onlyAtNight: false,
  gigabytes: 50,
  usedBytes: 3_800_000_000,
  voices: [
    voice('arthur', 'Arthur', 'en', true),
    voice('eleanor', 'Eleanor', 'en', true),
    voice('grace', 'Grace', 'en', false),
    voice('anna', 'Анна', 'ru', true),
  ],
})

describe('The voices in the settings', () => {
  let server: VoiceSettings
  let isBroken: boolean
  /** What an answer waits for. */
  let held: Promise<void> | null
  const sent: VoiceSettingsUpdate[] = []
  const asked: string[] = []
  const play = vi.fn<() => Promise<void>>(() => Promise.resolve())
  const pause = vi.fn<() => void>()

  beforeEach(() => {
    server = usual()
    isBroken = false
    held = null
    sent.length = 0
    asked.length = 0
    failure.mockClear()
    play.mockClear()
    pause.mockClear()
    vi.stubGlobal(
      'Audio',
      class {
        play = play
        pause = pause
      },
    )
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: () => 'blob:sound', revokeObjectURL: () => undefined }))
    vi.mocked(api).mockImplementation(async (path, init) => {
      await held
      if (isBroken) return new Response(null, { status: 500 })
      if (String(path).endsWith('/sample')) {
        asked.push(String(path))
        return new Response('sound')
      }
      if (init?.method === 'PUT') {
        const chosen = JSON.parse(String(init.body)) as VoiceSettingsUpdate
        sent.push(chosen)
        server = { ...server, ...chosen, voices: server.voices.map((one) => ({ ...one, isOffered: chosen.voices.includes(one.id) })) }
      }
      return Response.json(server)
    })
  })

  const open = async () => {
    const page = mount(VoicesSettings)
    await flushPromises()
    return page
  }
  type Page = Awaited<ReturnType<typeof open>>
  const button = (page: Page, name: string) => page.findAll('button').find((one) => (one.attributes('aria-label') ?? one.text()) === name)
  const press = async (page: Page, name: string) => {
    const found = button(page, name)
    if (!found) throw new Error(`There is no "${name}"`)
    await found.trigger('click')
    await flushPromises()
  }

  it('shows the voices of each language, and which one is used at first', async () => {
    const page = await open()
    expect(page.findAll('h3').map((one) => one.text())).toEqual(['English', 'Русский'])
    expect(page.text()).toContain('About Arthur. Used at first')
    expect(page.text()).not.toContain('About Eleanor. Used at first')
    expect(page.text()).not.toContain('Grace')
    expect(page.text()).toContain('3.8 GB of 50 GB used')
  })

  it('says what a voice needs that this server cannot have speak, and still keeps what was chosen', async () => {
    server.voices = [
      { ...voice('edmund', 'Edmund', 'en', true), missing: 'card' },
      ...server.voices,
      { ...voice('sonya', 'Соня', 'ru', true), missing: 'model' },
    ]
    const page = await open()
    expect(page.text()).toContain('About Edmund. It needs a graphics card in the server')
    expect(page.text()).toContain('About Соня. It needs the newer docker-compose files of the voices')
    expect(page.text()).toContain('About Arthur. Used at first')
    expect(page.findAll('li').map((one) => one.get('p').text())).toEqual(['Arthur', 'Eleanor', 'Edmund', 'Анна', 'Соня'])
    expect(button(page, 'Listen to Edmund')?.attributes('disabled')).toBeDefined()
    expect(button(page, 'Offer Edmund')).toBeUndefined()
    expect(page.findAll('li a').map((one) => one.attributes('href'))).toEqual(Array(2).fill(expect.stringContaining('#give-the-server-voices')))
    await press(page, 'Offer Arthur')
    expect(sent.at(-1)?.voices).toEqual(['edmund', 'eleanor', 'anna', 'sonya'])
  })

  it('no longer offers a voice, and the next one is used at first', async () => {
    const page = await open()
    await press(page, 'Offer Arthur')
    expect(sent).toEqual([{ isOn: true, onlyAtNight: false, gigabytes: 50, voices: ['eleanor', 'anna'] }])
    expect(page.text()).toContain('About Eleanor. Used at first')
    expect(button(page, 'Offer Arthur')?.attributes('aria-checked')).toBe('false')
  })

  it('has more voices to add, where there are more', async () => {
    const page = await open()
    expect(page.findAll('button').filter((one) => one.text() === 'Add a voice')).toHaveLength(1)
    await press(page, 'Add a voice')
    expect(page.text()).toContain('About Grace')
    await press(page, 'Add Grace')
    expect(sent.at(-1)?.voices).toEqual(['arthur', 'eleanor', 'grace', 'anna'])
    expect(button(page, 'Offer Grace')?.attributes('aria-checked')).toBe('true')
    expect(button(page, 'Add a voice')).toBeUndefined()
  })

  it('lets one hear a voice, and stop it', async () => {
    const page = await open()
    await press(page, 'Listen to Анна')
    expect(asked).toEqual(['/api/v1/bookduet/voices/anna/sample'])
    expect(play).toHaveBeenCalledOnce()
    await press(page, 'Stop')
    expect(pause).toHaveBeenCalledOnce()
    await press(page, 'Listen to Анна')
    page.unmount()
    expect(pause).toHaveBeenCalledTimes(2)
  })

  /** Holds back all answers until the function it gives is called. */
  const hold = () => {
    let release = () => {}
    held = new Promise((done) => (release = done))
    return async () => {
      release()
      await flushPromises()
    }
  }

  it('speaks once, however often one was in a hurry', async () => {
    const page = await open()
    const release = hold()
    await press(page, 'Listen to Arthur')
    await press(page, 'Stop')
    await press(page, 'Listen to Arthur')
    await press(page, 'Listen to Eleanor')
    await press(page, 'Listen to Arthur')
    await release()
    expect(asked).toHaveLength(4)
    expect(play).toHaveBeenCalledOnce()
    await press(page, 'Stop')
    expect(pause).toHaveBeenCalledOnce()
    expect(failure).not.toHaveBeenCalled()
  })

  it('stays silent when the page was left before the sound came', async () => {
    const page = await open()
    const release = hold()
    await press(page, 'Listen to Arthur')
    page.unmount()
    await release()
    expect(asked).toHaveLength(1)
    expect(play).not.toHaveBeenCalled()
  })

  it('stops the book that the website reads aloud', async () => {
    const pauseBook = vi.fn<() => void>()
    registerAudioFocusOwner('tts', pauseBook)
    const page = await open()
    await press(page, 'Listen to Arthur')
    expect(pauseBook).toHaveBeenCalledOnce()
    releaseAudioFocusOwner('tts')
  })

  it('takes one change after the other', async () => {
    const page = await open()
    const release = hold()
    await press(page, 'Whole books only at night')
    for (const name of ['Whole books only at night', 'Voices are made on this server', 'Offer Arthur'])
      expect(button(page, name)?.attributes('disabled')).toBeDefined()
    expect(page.get('select').attributes('disabled')).toBeDefined()
    await release()
    expect(button(page, 'Offer Arthur')?.attributes('disabled')).toBeUndefined()
  })

  it('shows what the server has when its answer got lost', async () => {
    const page = await open()
    vi.mocked(api).mockImplementationOnce(async () => {
      server = { ...server, onlyAtNight: true }
      return new Response('<html>')
    })
    await press(page, 'Whole books only at night')
    expect(failure).not.toHaveBeenCalled()
    expect(button(page, 'Whole books only at night')?.attributes('aria-checked')).toBe('true')
    expect(button(page, 'Whole books only at night')?.attributes('disabled')).toBeUndefined()
  })

  it('turns the voices off as a whole', async () => {
    const page = await open()
    await press(page, 'Voices are made on this server')
    expect(sent.at(-1)?.isOn).toBe(false)
    expect(button(page, 'Offer Arthur')?.attributes('disabled')).toBeDefined()
    expect(button(page, 'Listen to Arthur')?.attributes('disabled')).toBeDefined()
    expect(button(page, 'Voices are made on this server')?.attributes('disabled')).toBeUndefined()
  })

  it('leaves whole books to the night, and gives them more space', async () => {
    const page = await open()
    await press(page, 'Whole books only at night')
    await page.get('select').setValue('200')
    await flushPromises()
    expect(sent.at(-1)).toMatchObject({ onlyAtNight: true, gigabytes: 200 })
    expect(page.text()).toContain('3.8 GB of 200 GB used')
  })

  it('keeps a space that somebody chose in another way', async () => {
    server.gigabytes = 70
    const page = await open()
    expect(page.get('select').element.value).toBe('70')
  })

  it('goes back when the server did not take it', async () => {
    const page = await open()
    isBroken = true
    await press(page, 'Whole books only at night')
    expect(failure).toHaveBeenCalledWith("The server didn't take that. Try again.")
    expect(button(page, 'Whole books only at night')?.attributes('aria-checked')).toBe('false')
    await press(page, 'Listen to Arthur')
    expect(failure).toHaveBeenLastCalledWith("Arthur can't be heard just now.")
  })

  it('says how to get voices when there are none', async () => {
    server.isSetUp = false
    const page = await open()
    expect(page.text()).toContain('No voices run beside this server yet')
    expect(page.get('a').attributes('href')).toContain('GUIDE.md#give-the-server-voices')
    expect(page.findAll('button')).toEqual([])
  })

  it('can be asked again when it did not load', async () => {
    isBroken = true
    const page = await open()
    isBroken = false
    await press(page, 'Retry')
    expect(page.text()).toContain('Arthur')
  })

  it('speaks Russian', async () => {
    await loadLocaleMessages('ru')
    activateI18nLocale('ru')
    const page = await open()
    expect(page.text()).toContain('Занято 3,8 ГБ из 50 ГБ')
    expect(page.text()).not.toContain('bookduet.')
    activateI18nLocale('en')
  })
})
