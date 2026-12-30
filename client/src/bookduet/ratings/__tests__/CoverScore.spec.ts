import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed, h } from 'vue'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { serverWith } from '../../__tests__/world'
import CoverScore from '../CoverScore.vue'
import LibraryRatings from '../LibraryRatings.vue'
import { forgetLibraryScores } from '../useLibraryScore'

const { user } = vi.hoisted(() => ({ user: { id: 100, isSuperuser: false } }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))

const scores = [{ bookId: 1, score: 4.4, ratings: 2_100_000 }]
const covers = (ids: number[]) => mount({ render: () => ids.map((bookId) => h(CoverScore, { bookId, key: bookId })) })
const settle = async () => {
  await flushPromises()
  await vi.advanceTimersByTimeAsync(60)
  await flushPromises()
}

beforeEach(async () => {
  await loadLocaleMessages('en')
  activateI18nLocale('en')
  user.id++
  forgetLibraryScores()
  vi.useFakeTimers()
})
afterEach(() => vi.useRealTimers())

describe('The score under a cover', () => {
  it('is asked for together with the others, and once', async () => {
    const { sent } = serverWith({ 'POST scores': scores })
    const page = covers([1, 2])
    await settle()
    expect(sent).toEqual([{ path: 'scores', method: 'POST', body: { bookIds: [1, 2] } }])
    const [first, second] = page.findAll('[data-testid=bookduet-cover-score]')
    expect(first!.text()).toMatch(/4\.4.*2\.1M/)
    expect(second!.text()).toBe('No ratings yet')
    page.unmount()
    covers([1])
    await settle()
    expect(sent).toHaveLength(1)
  })

  it('is not asked for once its cover has scrolled by', async () => {
    const { sent } = serverWith({ 'POST scores': scores })
    const page = covers([1])
    await flushPromises()
    page.unmount()
    await settle()
    expect(sent).toEqual([])
  })

  it('is not there when ratings are off', async () => {
    const { sent } = serverWith({ 'POST scores': scores, choice: { showsRatings: false } })
    const page = covers([1])
    await settle()
    expect(page.find('[data-testid=bookduet-cover-score]').exists()).toBe(false)
    expect(sent).toEqual([])
  })
})

describe('The ratings on the page of a book of the library', () => {
  const ratings = { score: 4.4, ratings: 10, sources: [{ id: 'openlibrary', name: 'Open Library', value: 4.3, outOf: 5, ratings: 10, ours: 4.4 }] }

  it('are the same card as elsewhere', async () => {
    serverWith({ 'ratings/9': { ratings } })
    const page = mount(LibraryRatings, { props: { bookId: 9 } })
    await flushPromises()
    expect(page.text()).toMatch(/Ratings\s*10 from 1 place.*Open Library/)
  })

  it('are not there when ratings are off', async () => {
    const { asked } = serverWith({ 'ratings/9': { ratings }, choice: { showsRatings: false } })
    const page = mount(LibraryRatings, { props: { bookId: 9 } })
    await flushPromises()
    expect(page.text()).toBe('')
    expect(asked).not.toContain('ratings/9')
  })
})
