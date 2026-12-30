import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { RatingSource, RatingSources } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { serverWith } from '../../discover/__tests__/world'
import RatingsSettings from '../RatingsSettings.vue'

const { failure, user } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>(), user: { id: 1, isSuperuser: true } }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))

const source = (id: string, name: string, more: Partial<RatingSource> = {}): RatingSource => ({
  id,
  name,
  isOn: true,
  rates: true,
  hasLists: false,
  isUnofficial: false,
  isForLists: false,
  ratesNarration: false,
  needsKey: false,
  hasKey: false,
  ...more,
})
const sources = (): RatingSources => ({
  sources: [
    source('openlibrary', 'Open Library'),
    source('hardcover', 'Hardcover', { needsKey: true, hasKey: true }),
    source('apple', 'Apple Books', { rates: false, hasLists: true }),
    source('nytimes', 'New York Times', { rates: false, hasLists: true, needsKey: true }),
    source('goodreads', 'Goodreads', { isUnofficial: true }),
    source('audible', 'Audible', { isUnofficial: true, isOn: false, ratesNarration: true }),
  ],
  library: { on: true, done: 5200, all: 20_000, daysLeft: 2 },
})

describe('The settings of the ratings', () => {
  let server: ReturnType<typeof serverWith>
  let nextUser = 0

  beforeEach(async () => {
    Object.assign(user, { id: ++nextUser, isSuperuser: true })
    failure.mockClear()
    await loadLocaleMessages('en')
    activateI18nLocale('en')
    const done = {}
    server = serverWith({
      sources: sources(),
      library: done,
      'sources/goodreads': done,
      'sources/audible': done,
      'sources/nytimes': done,
      'sources/hardcover': done,
    })
  })

  const open = async () => {
    const page = mount(RatingsSettings)
    await flushPromises()
    return page
  }
  const group = (page: VueWrapper, name: string) => {
    const found = page.findAll('section').find((one) => one.find('h2').exists() && one.get('h2').text() === name)
    if (!found) throw new Error(`There is no "${name}"`)
    return found
  }
  const row = (page: VueWrapper, name: string) => page.findAll('li').find((one) => one.get('p').text() === name)!
  const turn = async (at: Pick<VueWrapper, 'get'>) => {
    await at.get('[role=switch]').trigger('click')
    await flushPromises()
  }

  it('puts the sites under what they are for', async () => {
    const page = await open()
    const said = (name: string) =>
      group(page, name)
        .findAll('li')
        .map((one) => one.findAll('p').map((p) => p.text()))
    expect(said('This server asks')).toEqual([
      ['Open Library', 'Free and open.'],
      ['Hardcover', 'A catalogue made by readers. Signed in.'],
    ])
    expect(said('Bestseller lists')).toEqual([
      ['Apple Books', 'By country.'],
      ['New York Times', 'The American lists of the week. Needs a free key.'],
    ])
    expect(said('Off until you choose')).toEqual([
      ['Goodreads', 'Not official, may stop working.'],
      ['Audible', 'Also rates the narration. Not official, may stop working.'],
    ])
    expect(page.findAll('li [role=switch]').map((one) => one.attributes('aria-checked'))).toEqual(['true', 'true', 'true', 'false', 'true', 'false'])
    expect(row(page, 'New York Times').get('[role=switch]').attributes('disabled')).toBeDefined()
  })

  it('turns the ratings off for the reader', async () => {
    const page = await open()
    const first = page.findAll('section')[0]!
    expect(first.text()).toContain('In lists, on covers and on book pages')
    await turn(first)
    expect(server.sent).toEqual([{ path: 'choice', method: 'PUT', body: { showsRatings: false } }])
  })

  it('turns a site on and off, and says for which books', async () => {
    const page = await open()
    await turn(row(page, 'Audible'))
    expect(server.sent.at(-1)).toEqual({ path: 'sources/audible', method: 'PUT', body: { on: true } })
    expect(row(page, 'Audible').find('input[type=checkbox]').exists()).toBe(false)
    await row(page, 'Goodreads').get('input[type=checkbox]').trigger('change')
    await flushPromises()
    expect(server.sent.at(-1)).toEqual({ path: 'sources/goodreads', method: 'PUT', body: { lists: true } })
  })

  it('takes a key and gives it back', async () => {
    const page = await open()
    const times = () => row(page, 'New York Times')
    await times().get('button').trigger('click')
    expect(times().get('button').text()).toBe('Add key')
    const field = times().get('input[aria-label="Key for New York Times"]')
    expect(field.classes()).toContain('input-secret')
    expect(times().get('button[type=submit]').attributes('disabled')).toBeDefined()
    await field.setValue(' abc ')
    await times().get('form').trigger('submit')
    await flushPromises()
    expect(server.sent.at(-1)).toEqual({ path: 'sources/nytimes', method: 'PUT', body: { token: 'abc' } })
    expect(times().find('form').exists()).toBe(false)

    await row(page, 'Hardcover').get('button').trigger('click')
    expect(row(page, 'Hardcover').get('button').text()).toBe('Change')
    expect(row(page, 'Hardcover').get('button[type=submit]').text()).toBe('Sign out')
    await row(page, 'Hardcover').get('form').trigger('submit')
    await flushPromises()
    expect(server.sent.at(-1)).toEqual({ path: 'sources/hardcover', method: 'PUT', body: { token: '' } })
  })

  it('says how far the library is and stops rating it', async () => {
    const page = await open()
    const last = page.findAll('section').at(-1)!
    expect(last.text()).toContain('Rate every book of the library')
    expect(last.text()).toContain('5,200 of 20,000, about 2 days left')
    expect(last.html()).toContain('width: 26%')
    await turn(last)
    expect(server.sent.at(-1)).toEqual({ path: 'library', method: 'PUT', body: { on: false } })
  })

  it('says so when something was not saved', async () => {
    server.all['sources/audible'] = 500
    const page = await open()
    await turn(row(page, 'Audible'))
    expect(failure).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('says why a key was not saved, and keeps what was typed', async () => {
    const page = await open()
    vi.mocked(api).mockResolvedValueOnce(Response.json({ errorCode: 'REQUEST_ENCRYPTION_KEY_MISSING' }, { status: 409 }))
    const times = () => row(page, 'New York Times')
    await times().get('button').trigger('click')
    await times().get('input[aria-label]').setValue('abc')
    await times().get('form').trigger('submit')
    await flushPromises()
    expect(failure).toHaveBeenCalledWith(expect.stringContaining('REQUEST_ENCRYPTION_KEY'))
    expect((times().get('input[aria-label]').element as HTMLInputElement).value).toBe('abc')
  })

  it('leaves the sites to the owner', async () => {
    user.isSuperuser = false
    const page = await open()
    expect(page.text()).toContain('The owner of the server chooses where the scores come from.')
    expect(page.findAll('[role=switch]')).toHaveLength(1)
    expect(server.asked).not.toContain('sources')
  })
})
