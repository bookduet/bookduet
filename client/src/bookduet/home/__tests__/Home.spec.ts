import { DOMWrapper, enableAutoUnmount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed, reactive } from 'vue'
import { VueDraggable } from 'vue-draggable-plus'
import {
  type Bestsellers,
  type CurrentlyReadingBook,
  type CurrentlyReadingWidgetData,
  type ForYou,
  HOME_AT_FIRST,
  HOME_PARTS,
  type HighlightOfTheDayWidgetData,
  type HomePart,
  type WeekAndGoal,
} from '@bookorbit/types'
import { resetLibraries } from '@/features/library/composables/useLibraries'
import { api } from '@/lib/api'
import { button, choices, inEnglish, openAt, pick, press, serverWith, settled, shown, texts } from '../../__tests__/world'

const { error, success, me, startTour, reading, passage, account } = vi.hoisted(() => ({
  error: vi.fn<(message: string) => void>(),
  success: vi.fn<(message: string) => void>(),
  me: vi.fn<() => Promise<void>>(),
  startTour: vi.fn<() => void>(),
  reading: vi.fn<() => Promise<CurrentlyReadingWidgetData>>(),
  passage: vi.fn<() => Promise<HighlightOfTheDayWidgetData | null>>(),
  account: { id: 5000, settings: { timezone: 'Europe/London' } as Record<string, unknown> },
}))
const user = reactive(account)
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user), me }) }))
vi.mock('@/features/auth/composables/usePermissions', () => ({ usePermissions: () => ({ hasPermission: () => true }) }))
vi.mock('@/features/onboarding/composables/useOnboardingTour', () => ({ useOnboardingTour: () => ({ maybeStartTour: startTour }) }))
vi.mock('@/features/dashboard/api/dashboard-widget.api', async (original) => ({
  ...(await original<object>()),
  fetchCurrentlyReading: reading,
  fetchHighlightOfTheDay: passage,
  fetchReadingStreak: () => Promise.reject(new Error('not here')),
  fetchMonthlyChallenge: () => Promise.reject(new Error('not here')),
}))
vi.mock('vue-sonner', () => ({ toast: { error, success } }))

const NOW = new Date('2026-12-30T18:20:00Z')
const zone = `zone=${encodeURIComponent(Intl.DateTimeFormat().resolvedOptions().timeZone)}`

enableAutoUnmount(afterEach)
beforeEach(async () => {
  vi.clearAllMocks()
  vi.useFakeTimers({ now: NOW, toFake: ['Date'] })
  user.id++
  user.settings = { timezone: 'Europe/London' }
  resetLibraries()
  reading.mockResolvedValue({ books: [] } as unknown as CurrentlyReadingWidgetData)
  passage.mockResolvedValue(null)
  await inEnglish()
})
afterEach(() => void vi.useRealTimers())

const body = () => new DOMWrapper(document.body)
const panel = () => body().get('[role=dialog]')
const cards = (page: VueWrapper) => page.findAll('section')
const names = (page: VueWrapper) => texts(page, 'section h2')
const card = (page: VueWrapper, name: string) => {
  const found = cards(page).find((one) => one.get('h2').text().startsWith(name))
  if (!found) throw new Error(`There is no "${name}" among ${names(page).join(', ')}`)
  return found
}
const link = (within: Parameters<typeof texts>[0], name: string) =>
  within.findAll('a').find((one) => one.text() === name || one.attributes('aria-label') === name)!

/** Home with only these parts, and a library. */
function homeWith(parts: readonly HomePart[], answers: Record<string, unknown> = {}) {
  return serverWith({ '/api/v1/libraries': [{ id: 1, name: 'Books' }], home: { parts }, ...answers })
}

const open = (bookId: number, title: string, more: Partial<CurrentlyReadingBook> = {}) =>
  ({
    bookId,
    title,
    authors: [`Author of ${title}`],
    progress: 34,
    hasCover: true,
    hasAudio: false,
    fileId: bookId * 10,
    fileFormat: 'epub',
    readFileId: bookId * 10,
    readFileFormat: 'epub',
    readAlongFileId: null,
    ...more,
  }) as CurrentlyReadingBook
const nowReading = (...books: CurrentlyReadingBook[]) => reading.mockResolvedValue({ books } as unknown as CurrentlyReadingWidgetData)

const week: WeekAndGoal = {
  minutes: 340,
  before: 290,
  year: 2026,
  finished: 31,
  goal: 40,
  brought: [
    {
      source: 'kindle',
      books: 14,
    },
  ],
  days: [40, 60, 20, 90, 70, 60, 0].map((minutes, at) => ({
    on: `2026-12-${24 + at}`,
    minutes,
  })),
}
const many = (name: string, count = 8) => Array.from({ length: count }, (_, at) => shown(`${name}${at}`, `${name} ${at + 1}`))
const guard = { ...shown('guard', 'Белая гвардия', { score: 4.3, ratings: 48_000, bookId: 4 }), author: 'Михаил Булгаков' }
const forYou: ForYou = {
  from: 251,
  rows: [
    { id: 'pick', kind: 'Pick', books: [{ ...guard, because: ['Михаил Булгаков'], likedByAuthor: 2 }, shown('nose', 'The Nose', { bookId: 5 })] },
    { id: 'dune', kind: 'BecauseOf', about: 'Dune', books: many('Like Dune') },
    { id: 'wool', kind: 'BecauseOf', about: 'Wool', books: many('Like Wool', 2) },
    { id: 'loved', kind: 'LovedInGenres', about: 'fantasy', books: many('Loved') },
    { id: 'short', kind: 'Short', books: many('Short') },
    { id: 'audio', kind: 'NowAsAudio', books: many('Heard') },
  ],
}
const placed = (books: ReturnType<typeof shown>[]) => books.map((book, at) => ({ ...book, place: at + 1 }))
const updatedAt = NOW.getTime() - 3 * 3_600_000
const british: Bestsellers = {
  country: 'GB',
  isAll: true,
  lists: [
    {
      id: 'gb-audio',
      name: 'Audible UK',
      audio: true,
      updatedAt,
      books: placed(many('Heard', 1)),
    },
    {
      id: 'gb-books',
      name: 'Apple Books UK',
      audio: false,
      updatedAt,
      books: placed([
        shown('mary', 'Project Hail Mary', {
          score: 4.5,
          ratings: 98e4,
        }),
        shown('new', 'A new novel'),
        shown('dune', 'Dune', { score: 4.3 }),
      ]),
    },
    {
      id: 'gb-more',
      name: 'Another list',
      audio: false,
      updatedAt,
      books: placed(many('More', 7)),
    },
  ],
}
const german: Bestsellers = {
  country: 'DE',
  isAll: true,
  lists: [{ id: 'de', name: 'Apple Books DE', audio: false, updatedAt, books: placed(many('Buch', 2)) }],
}

describe('Home', () => {
  it('greets the reader by their clock and has every part in its order', async () => {
    nowReading(open(1, 'Жизнь Пи'))
    homeWith(HOME_AT_FIRST, {
      'reading/week': week,
      'taste/for-you': forYou,
      bestsellers: british,
      'home/last-open': { books: [] },
      'home/next': {
        parts: [
          {
            book: shown('guns', 'The Guns of Avalon'),
            series: 'Amber',
            number: 2,
            after: 'Nine Princes in Amber',
          },
        ],
      },
      'home/added': { books: many('Added', 2) },
    })
    const { page, router } = await openAt('/')
    expect(router.currentRoute.value.name).toBe('dashboard')
    expect(page.get('h1').text()).toBe('Good evening')
    expect(names(page)).toEqual([
      'Continue',
      'This week and goal',
      'Picked for you',
      'Next in your series',
      'Because you liked Dune',
      'Because you liked Wool',
      'Bestsellers Apple Books UK, 3 hours ago',
      'Just added',
    ])
    expect(page.findAll('section[aria-busy=true]')).toHaveLength(0)
  })

  it.each([
    ['2026-12-30T02:00:00Z', 'Good evening'],
    ['2026-12-30T09:00:00Z', 'Good morning'],
    ['2026-12-30T14:00:00Z', 'Good afternoon'],
  ])('at %s says %s', async (now, says) => {
    vi.setSystemTime(new Date(now))
    homeWith([])
    expect((await openAt('/')).page.get('h1').text()).toBe(says)
  })

  it('leaves out what has nothing to show, and says so when that is everything', async () => {
    homeWith(['Continue', 'Pick', 'Series', 'BecauseOf', 'Bestsellers', 'Added', 'Loved', 'Wanted', 'Authors', 'Short', 'Audio', 'Passage'], {
      'taste/for-you': {
        from: 0,
        rows: [],
      },
      bestsellers: {
        ...british,
        lists: [],
      },
      'home/last-open': { books: [] },
      'home/next': { parts: [] },
      'home/added': { books: [] },
      'home/wanted': { books: [] },
      'home/authors': { books: [] },
    })
    const { page } = await openAt('/')
    expect(cards(page)).toHaveLength(0)
    const nothing = page.get('p.only\\:block')
    expect(nothing.text()).toBe('Nothing to show yet. Open a book, or say what you like in My taste.')
    expect(nothing.element.parentElement!.children).toHaveLength(1)
  })

  it('says how to fill a Home that is empty', async () => {
    homeWith([])
    const { page } = await openAt('/')
    expect(page.text()).toContain('Home is empty. Press Arrange to add something.')
  })

  it('says when it could not be loaded, as a whole or in part', async () => {
    const { all } = homeWith(['Week', 'Added'], { home: 500, 'reading/week': 500, 'home/added': 500 })
    const { page } = await openAt('/')
    expect(page.get('[role=alert]').text()).toContain('The server has no answer right now.')
    expect(page.text()).not.toContain('Arrange')
    all['home'] = { parts: ['Week', 'Added'] }
    await press(page, 'Try again')
    expect(names(page)).toEqual(['This week and goal', 'Just added'])
    expect(page.findAll('[role=alert]')).toHaveLength(2)
    all['reading/week'] = week
    await press(card(page, 'This week') as unknown as VueWrapper, 'Try again')
    expect(card(page, 'This week').text()).toContain('5 h 40')
    expect(page.findAll('[role=alert]')).toHaveLength(1)
  })

  it('welcomes who has no library yet, and says when the libraries could not be loaded', async () => {
    const { all } = serverWith({ '/api/v1/libraries': 500, home: { parts: [] } })
    const { page } = await openAt('/')
    expect(page.find('[role=alert]').exists()).toBe(true)
    all['/api/v1/libraries'] = []
    await press(page, 'Try again')
    expect(page.find('[role=alert]').exists()).toBe(false)
    expect(page.text()).not.toContain('Home is empty')
    expect(page.findAll('h2').length).toBeGreaterThan(0)
  })

  it('starts the tour, but not when coming back from a PDF', async () => {
    vi.useRealTimers()
    vi.useFakeTimers({ now: NOW, toFake: ['Date', 'setTimeout', 'clearTimeout'] })
    homeWith([])
    const { router } = await openAt('/')
    vi.advanceTimersByTime(500)
    expect(startTour).toHaveBeenCalledOnce()
    await router.push('/read/1/2?format=pdf')
    await router.push('/')
    await settled()
    vi.advanceTimersByTime(500)
    expect(startTour).toHaveBeenCalledOnce()
    await router.push('/read/1/2?format=epub')
    await router.push('/')
    await settled()
    vi.advanceTimersByTime(500)
    expect(startTour).toHaveBeenCalledTimes(2)
  })
})

describe('Home that was arranged elsewhere', () => {
  const answers = { 'home/added': { books: many('Added', 1) }, 'home/wanted': { books: many('Wanted', 1) }, 'reading/week': week }

  it('is asked for again when the page is opened or looked at again', async () => {
    const { all } = homeWith(['Added'], answers)
    const { page, router } = await openAt('/')
    all.home = { parts: ['Added', 'Wanted'] }
    window.dispatchEvent(new Event('focus'))
    await settled()
    expect(names(page)).toEqual(['Just added', 'Want to read'])
    await router.push('/discover/for-you')
    all.home = { parts: ['Wanted'] }
    await router.push('/')
    await settled()
    expect(names(page)).toEqual(['Want to read'])
  })

  it('stays as the reader has it while that is being saved', async () => {
    const { all } = homeWith(['Added', 'Wanted'], answers)
    const { page } = await openAt('/')
    await press(page, 'Arrange')
    let save = () => {}
    const usual = vi.mocked(api).getMockImplementation()!
    vi.mocked(api).mockImplementation((path, init) =>
      init?.method === 'PUT' ? new Promise((resolve) => (save = () => resolve(new Response(null, { status: 204 })))) : usual(path, init),
    )
    await press(panel() as unknown as VueWrapper, 'Take away: Just added')
    window.dispatchEvent(new Event('focus'))
    await settled()
    expect(names(page)).toEqual(['Want to read'])
    save()
    await settled()
    all.home = { parts: ['Added'] }
    window.dispatchEvent(new Event('focus'))
    await settled()
    expect(names(page)).toEqual(['Just added'])
  })

  it('keeps a later change when an earlier one was not saved', async () => {
    homeWith(['Added', 'Wanted', 'Week'], answers)
    const { page } = await openAt('/')
    await press(page, 'Arrange')
    const usual = vi.mocked(api).getMockImplementation()!
    const saves: ((response: Response) => void)[] = []
    vi.mocked(api).mockImplementation((path, init) => (init?.method === 'PUT' ? new Promise((resolve) => saves.push(resolve)) : usual(path, init)))
    await press(panel() as unknown as VueWrapper, 'Take away: Just added')
    await press(panel() as unknown as VueWrapper, 'Take away: Want to read')
    saves[0]!(new Response(null, { status: 500 }))
    await settled()
    expect(names(page)).toEqual(['This week and goal'])
    saves[1]!(new Response(null, { status: 204 }))
    await settled()
    expect(names(page)).toEqual(['This week and goal'])
    expect(error).not.toHaveBeenCalled()
  })

  it('takes back the libraries that the old dashboard was kept to, as nothing here shows or changes them', async () => {
    user.settings = { dashboardConfig: { libraryIds: [1], readingGoal: 40 } }
    const { sent } = homeWith(['Added'], answers)
    const { page } = await openAt('/')
    expect(sent).toEqual([{ path: '/api/v1/users/me/settings', method: 'PATCH', body: { settings: { dashboardConfig: { readingGoal: 40 } } } }])
    expect(names(page)).toEqual(['Just added'])
  })
})

describe('Continue', () => {
  it('has the book that was open last, wherever that was', async () => {
    nowReading(open(1, 'Dune'), open(2, 'Жизнь Пи', { secondsLeft: 27_600, audioFileId: 21, audioFileFormat: 'm4b' }), open(3, 'Wool'))
    homeWith(['Continue'], {
      'home/last-open': {
        books: [
          { bookId: 2, at: NOW.getTime() - 20 * 60_000, onPhone: true },
          { bookId: 1, at: NOW.getTime() - 86_400_000 * 3, onPhone: false },
        ],
      },
    })
    const { page } = await openAt('/')
    const shows = card(page, 'Continue')
    expect(link(shows, 'Жизнь Пи').attributes('href')).toBe('/book/2')
    expect(shows.text()).toContain('Author of Жизнь Пи')
    expect(shows.text()).toContain('34%, about 7 h 40 left. Last on your phone, 20 minutes ago.')
    expect(shows.get('.bg-primary[style]').attributes('style')).toBe('width: 34%;')
    expect(link(shows, 'Read').attributes('href')).toBe('/read/2/20?format=epub')
    expect(link(shows, 'Listen').attributes('href')).toBe('/read/2/21?format=m4b')
    expect(shows.text()).toContain('Also open: Dune, Wool')
    expect(link(shows, 'Dune').attributes('href')).toBe('/book/1')
  })

  it('greys out Listen with the reason, when there is no recording', async () => {
    nowReading(open(1, 'Dune', { secondsLeft: null }))
    homeWith(['Continue'], { 'home/last-open': { books: [{ bookId: 1, at: NOW.getTime() - 86_400_000 * 3, onPhone: false }] } })
    const { page } = await openAt('/')
    const listen = button(page, 'Listen')
    expect(listen.attributes('disabled')).toBeDefined()
    expect(page.get(`#${listen.attributes('aria-describedby')}`).text()).toBe('There is no recording of it in your library.')
    expect(card(page, 'Continue').text()).toContain('34%. Last opened 3 days ago.')
    expect(page.text()).not.toContain('Also open')
  })

  it('has no Read for a book that can only be heard', async () => {
    nowReading(open(1, 'Dune', { fileFormat: 'm4b', readFileId: null, readFileFormat: null, audioFileId: 10, audioFileFormat: 'm4b' }))
    homeWith(['Continue'], { 'home/last-open': 500 })
    const { page } = await openAt('/')
    expect(link(page, 'Read')).toBeUndefined()
    expect(link(page, 'Listen').attributes('href')).toBe('/read/1/10?format=m4b')
    expect(card(page, 'Continue').text()).toContain('34%.')
  })
})

describe('This week and goal', () => {
  it('has the time, a bar for each day and the books of the year', async () => {
    const { asked } = homeWith(['Week'], { 'reading/week': week })
    const { page } = await openAt('/')
    const shows = card(page, 'This week')
    expect(asked).toContain(`reading/week?${zone}`)
    expect(link(shows, 'My reading').attributes('href')).toBe('/my-reading')
    expect(texts(shows, 'p')).toEqual(['5 h 40', '50 min more than the week before', '31 of 40 books', 'in 2026, with 14 from your Kindle history'])
    expect(shows.findAll('li')).toHaveLength(7)
    expect(texts(shows, 'li')[0]).toBe('Thursday: 40 min')
    expect(shows.findAll('li [style]').map((bar) => bar.attributes('style'))[3]).toBe('height: 100%;')
    expect(shows.get('.rounded-full .rounded-full').attributes('style')).toBe('width: 77.5%;')
  })

  it.each([
    [{ before: 340 }, 'as much as the week before'],
    [{ before: 440 }, '1 h 40 less than the week before'],
    [{ brought: [] }, 'in 2026'],
    [
      {
        brought: [
          {
            source: 'kindle',
            books: 14,
          },
          {
            source: 'goodreads',
            books: 3,
          },
        ],
      },
      'in 2026, with 17 from your histories',
    ],
    // Neither has a name to say.
    [{ brought: [{ source: 'csv', books: 14 }] }, 'in 2026, with 14 from your histories'],
    [{ brought: [{ source: 'said', books: 2 }] }, 'in 2026, with 2 from your histories'],
    [{ goal: undefined, finished: 1 }, '1 book'],
  ])('with %j says "%s"', async (more, says) => {
    homeWith(['Week'], { 'reading/week': { ...week, ...more } })
    expect(texts(card((await openAt('/')).page, 'This week'), 'p')).toContain(says)
  })

  it('sets the goal, and changes it', async () => {
    const { all, sent } = homeWith(['Week'], { 'reading/week': { ...week, goal: undefined } })
    const { page } = await openAt('/')
    await press(page, 'Set a goal for the year')
    const dialog = panel()
    expect(dialog.text()).toContain('Books to finish in 2026')
    await dialog.get('input').setValue('40')
    all['reading/week'] = week
    await dialog.get('form').trigger('submit')
    await settled()
    expect(sent).toEqual([{ path: '/api/v1/users/me/settings', method: 'PATCH', body: { settings: { dashboardConfig: { readingGoal: 40 } } } }])
    expect(body().find('[role=dialog]').exists()).toBe(false)
    expect(page.text()).toContain('31 of 40 books')

    await press(page, 'Change the goal')
    expect((panel().get('input').element as HTMLInputElement).value).toBe('40')
    all['PATCH /api/v1/users/me/settings'] = 500
    await panel().get('form').trigger('submit')
    await settled()
    expect(error).toHaveBeenCalledOnce()
    expect(body().find('[role=dialog]').exists()).toBe(true)
    await press(panel() as unknown as VueWrapper, 'Cancel')
    expect(body().find('[role=dialog]').exists()).toBe(false)
  })
})

describe('One book', () => {
  it('is picked from the own books with the reason, and another one is a press away', async () => {
    const { asked } = homeWith(['Pick'], { 'taste/for-you': forYou })
    const { page } = await openAt('/')
    expect(asked.filter((path) => path.startsWith('taste'))).toEqual(['taste/for-you?language=en&mine=true'])
    const shows = card(page, 'Picked for you')
    expect(link(shows, 'Белая гвардия').attributes('href')).toBe('/book/4')
    expect(shows.text()).toMatch(/4\.3.*48K.*You liked 2 books by Михаил Булгаков/s)
    expect(link(shows, 'Read: Белая гвардия').attributes('href')).toBe('/book/4')
    await press(page, 'Another')
    expect(shows.text()).toContain('The Nose')
    expect(shows.text()).toContain('Author of The Nose')
    await press(page, 'Another')
    expect(shows.text()).toContain('Белая гвардия')
  })

  it('is the next one of a series', async () => {
    const guns = {
      book: shown('guns', 'The Guns of Avalon', { score: 4.3, ratings: 62_000 }),
      series: 'Amber',
      number: 2,
      after: 'Nine Princes in Amber',
    }
    const { all } = homeWith(['Series'], { 'home/next': { parts: [guns] } })
    const { page } = await openAt('/')
    const shows = card(page, 'Next in your series')
    expect(shows.text()).toMatch(/The Guns of Avalon.*4\.3.*62K.*Amber 2, after Nine Princes in Amber\./s)
    expect(link(shows, 'Read: The Guns of Avalon').attributes('href')).toBe('/discover/book/guns')
    expect(texts(page, 'button')).not.toContain('Another')
    page.unmount()
    all['home/next'] = { parts: [guns, { ...guns, book: shown('half', 'Wool 2') }] }
    const { page: again } = await openAt('/')
    await press(again, 'Another')
    expect(card(again, 'Next in your series').text()).toContain('Wool 2')
  })
})

describe('Rows of books', () => {
  it('are of the suggestions, which are asked for once', async () => {
    const { asked } = homeWith(['BecauseOf', 'Loved', 'Short', 'Audio'], { 'taste/for-you': forYou })
    const { page } = await openAt('/')
    expect(asked.filter((path) => path.startsWith('taste'))).toEqual(['taste/for-you?language=en'])
    expect(names(page)).toEqual([
      'Because you liked Dune',
      'Because you liked Wool',
      'Loved in fantasy The genres you finish most',
      'Short, for one evening',
      'Yours, now as audiobooks',
    ])
    const dune = card(page, 'Because you liked Dune')
    expect(dune.findAll('li')).toHaveLength(6)
    expect(link(dune, 'See all: Because you liked Dune').attributes('href')).toBe('/discover/for-you')
  })

  it('have the bestsellers of the country, the best first and those without ratings at the end', async () => {
    homeWith(['Bestsellers'], { bestsellers: british })
    const { page, router } = await openAt('/')
    const shows = card(page, 'Bestsellers')
    expect(texts(shows, 'li .font-semibold.block')).toEqual(['Project Hail Mary', 'Dune', 'A new novel'])
    await link(shows, 'See all: Bestsellers').trigger('click')
    await settled()
    expect(router.currentRoute.value.query).toEqual({ country: 'GB', list: 'gb-books', audio: 'false' })
  })

  it('have bestsellers that the reader neither read nor refused, so that others take their place', async () => {
    const selling = (...books: ReturnType<typeof shown>[]) => ({ ...british, lists: [{ ...british.lists[1]!, books: placed(books) }] })
    const done = [shown('mary', 'Project Hail Mary', { score: 4.5, state: 'Read' }), shown('dull', 'A dull one', { score: 4.4, mark: 'Never' })]
    const { all } = homeWith(['Bestsellers'], {
      bestsellers: selling(...done, shown('dune', 'Dune', { score: 4.3, state: 'Yours' }), ...many('More', 6)),
    })
    const { page } = await openAt('/')
    expect(texts(card(page, 'Bestsellers'), 'li .font-semibold.block')).toEqual(['Dune', 'More 1', 'More 2', 'More 3', 'More 4', 'More 5'])
    all.bestsellers = selling(...done)
    expect(cards((await openAt('/')).page)).toHaveLength(0)
  })

  it('have the list that was chosen, which "See all" opens', async () => {
    homeWith(['Bestsellers'], { bestsellers: british, home: { parts: ['Bestsellers'], list: { country: 'GB', id: 'gb-audio' } } })
    const { page } = await openAt('/')
    const shows = card(page, 'Bestsellers')
    expect(shows.get('h2').text()).toContain('Audible UK')
    await link(shows, 'See all: Bestsellers').trigger('click')
    await settled()
    expect(page.text()).toContain('Audible UK')
    expect(page.text()).not.toContain('Apple Books UK')
  })

  it('have the own books, and show all of them on request', async () => {
    const { asked } = homeWith(['Added', 'Wanted', 'Authors'], {
      'home/added': { books: many('Added') },
      'home/wanted': { books: many('Wanted', 2) },
      'home/authors': { books: many('Theirs') },
    })
    const { page } = await openAt('/')
    expect(names(page)).toEqual(['Just added', 'Want to read', 'Your authors'])
    expect(asked.filter((path) => path.startsWith('home/')).sort()).toEqual(['home/added', 'home/authors', 'home/wanted'])
    expect(card(page, 'Just added').findAll('li')).toHaveLength(6)
    await press(page, 'See all: Just added')
    expect(card(page, 'Just added').findAll('li')).toHaveLength(8)
    await press(page, 'Fewer: Just added')
    expect(card(page, 'Just added').findAll('li')).toHaveLength(6)
    expect(texts(card(page, 'Want to read'), 'button')).not.toContain('See all')
  })
})

describe('A passage, the streak and the challenge', () => {
  const marked = (text: string, more: Partial<HighlightOfTheDayWidgetData> = {}) =>
    ({
      annotationId: 3,
      text,
      note: null,
      bookTitle: 'Dune',
      bookId: 7,
      hasCover: true,
      chapterTitle: 'Chapter 1',
      createdAt: '',
      ...more,
    }) satisfies object

  it('shows what was marked, and another one', async () => {
    passage.mockResolvedValue({
      ...marked('Fear is the mind-killer.'),
      others: [marked('The spice must flow.', { bookTitle: null, chapterTitle: null })],
    })
    homeWith(['Passage'])
    const { page } = await openAt('/')
    const shows = card(page, 'A passage you marked')
    expect(shows.get('blockquote').text()).toBe('Fear is the mind-killer.')
    expect(link(shows, 'Dune, Chapter 1').attributes('href')).toBe('/book/7?tab=highlights&annotationId=3')
    await press(page, 'Another')
    expect(shows.get('blockquote').text()).toBe('The spice must flow.')
    expect(link(shows, 'Untitled')).toBeDefined()
  })

  it('has the cards of BookOrbit', async () => {
    homeWith(['Streak', 'Challenge'])
    const { page } = await openAt('/')
    expect(page.findAllComponents({ name: 'ReadingStreakWidget' })).toHaveLength(1)
    expect(page.findAllComponents({ name: 'MonthlyChallengeWidget' })).toHaveLength(1)
  })
})

describe('Arrange Home', () => {
  const answers = { bestsellers: british, 'reading/week': week, 'home/added': { books: many('Added', 1) } }
  const saved = (sent: { path: string; body: unknown }[]) =>
    sent.filter(({ path }) => path === 'home').map(({ body }) => (body as { parts: string[] }).parts)
  const inList = () => texts(panel(), 'ul:first-of-type [data-part] > div > p:first-child')

  async function arranging(parts: HomePart[], more: Record<string, unknown> = {}) {
    const server = homeWith(parts, { ...answers, ...more })
    const { page } = await openAt('/')
    await press(page, 'Arrange')
    return { ...server, page }
  }

  it('has what is on Home and what could be', async () => {
    await arranging([...HOME_AT_FIRST])
    expect(panel().get('h2').text()).toBe('Arrange Home')
    expect(panel().text()).toContain('Drag to move, ✕ to take away. Your phone keeps its own arrangement.')
    const [on, off] = panel().findAll('ul')
    const rowsOf = (list: typeof on) => list!.findAll('li').map((row) => texts(row, 'p').join('|'))
    expect(rowsOf(on)).toEqual([
      'Continue',
      'This week and goal',
      'Picked for you',
      'Next in your series',
      'Because you liked ...|Up to 3 rows',
      'Bestsellers|Apple Books UK. Change list',
      'Just added',
    ])
    expect(panel().get('h3').text()).toBe('Add to Home')
    expect(rowsOf(off)).toEqual([
      'Loved in your genres|Many readers, high score',
      'Want to read',
      'Your authors|Unread books by those you read most',
      'Short, for one evening',
      'Yours, now as audiobooks',
      'A passage you marked',
      'Reading streak',
      'Monthly challenge',
    ])
    await press(panel() as unknown as VueWrapper, 'Done')
    expect(body().find('[role=dialog]').exists()).toBe(false)
  })

  it('takes away and adds at once, and Home behind it changes', async () => {
    const { page, sent } = await arranging(['Week', 'Added'])
    await press(panel() as unknown as VueWrapper, 'Take away: This week and goal')
    expect(names(page)).toEqual(['Just added'])
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Add: This week and goal')
    await press(panel() as unknown as VueWrapper, 'Add: This week and goal')
    expect(names(page)).toEqual(['Just added', 'This week and goal'])
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Take away: This week and goal')
    expect(saved(sent)).toEqual([['Added'], ['Added', 'Week']])
  })

  it('moves by keyboard and by dragging', async () => {
    const { page, sent } = await arranging(['Week', 'Added', 'Bestsellers'])
    const grip = () => panel().get('[data-part=Added] [data-grip]')
    await grip().trigger('keydown', { key: 'ArrowUp' })
    await settled()
    expect(inList().slice(0, 3)).toEqual(['Just added', 'This week and goal', 'Bestsellers'])
    expect(document.activeElement).toBe(grip().element)
    expect(panel().get('[role=status].sr-only').text()).toBe('Just added is number 1 of 3')
    await grip().trigger('keydown', { key: 'ArrowUp' })
    await settled()
    page.getComponent(VueDraggable).vm.$emit('update:modelValue', ['Bestsellers', 'Added', 'Week'])
    await settled()
    expect(names(page).map((name) => name.slice(0, 11))).toEqual(['Bestsellers', 'Just added', 'This week a'])
    expect(saved(sent)).toEqual([
      ['Added', 'Week', 'Bestsellers'],
      ['Bestsellers', 'Added', 'Week'],
    ])
  })

  it('has nothing to add when everything is there', async () => {
    await arranging([...HOME_PARTS], { 'taste/for-you': forYou })
    expect(panel().find('h3').exists()).toBe(false)
  })

  it('changes the list of bestsellers, of another country too', async () => {
    const { page, sent, all } = await arranging(['Bestsellers'], { 'bestsellers?country=DE': german })
    const within = panel() as unknown as VueWrapper
    await press(within, 'Change list')
    expect(choices(within, 'List')).toEqual(['Apple Books UK', 'Another list', 'Audible UK'])
    expect(
      panel()
        .findAll('optgroup')
        .map((group) => group.attributes('label')),
    ).toEqual(['Books', 'Audiobooks'])
    await pick(within, 'List', 'gb-more')
    expect(names(page)[0]).toContain('Another list')
    await pick(within, 'Country', 'DE')
    expect(names(page)[0]).toContain('Apple Books DE')
    expect(sent.map(({ body }) => body)).toEqual([
      { parts: ['Bestsellers'], list: { country: 'GB', id: 'gb-more' } },
      { parts: ['Bestsellers'], list: { country: 'DE', id: 'de' } },
    ])
    all['bestsellers?country=US'] = { country: 'US', isAll: true, lists: [] }
    await pick(within, 'Country', 'US')
    expect(panel().text()).toContain('This shop has no such list for this country.')
    expect(names(page)[0]).toContain('Apple Books DE')
    expect(sent).toHaveLength(2)
  })

  it('copies the arrangement of the phone, once a phone has told it', async () => {
    const onPhone = ['Added', 'Week'] satisfies HomePart[]
    const list = { country: 'GB', id: 'gb-more' }
    const { page, sent } = await arranging([], { home: { parts: ['Week', 'Bestsellers'], list, onPhone } })
    await press(panel() as unknown as VueWrapper, 'Copy the arrangement of my phone')
    expect(names(page)).toEqual(['Just added', 'This week and goal'])
    expect(sent.map(({ body }) => body)).toEqual([{ parts: ['Added', 'Week'], list }])
    expect(panel().get('[role=status].sr-only').text()).toBe('Home is arranged as on your phone')
    // Still there for the next time.
    expect(button(panel() as unknown as VueWrapper, 'Copy the arrangement of my phone').exists()).toBe(true)
  })

  it('has nothing to copy without a phone', async () => {
    await arranging(['Week'])
    expect(panel().text()).not.toContain('Copy the arrangement')
  })

  it('goes back to what the server has when it could not be saved', async () => {
    const { page } = await arranging(['Week', 'Added'], { 'PUT home': 500 })
    await press(panel() as unknown as VueWrapper, 'Take away: This week and goal')
    expect(error).toHaveBeenCalledOnce()
    expect(names(page)).toEqual(['This week and goal', 'Just added'])
  })
})

describe('The menu of a row', () => {
  async function choose(name: string, says: string) {
    const trigger = body().get(`button[aria-label="More for ${name}"]`)
    await trigger.trigger('pointerdown', { button: 0, pointerType: 'mouse' })
    await trigger.trigger('click')
    await settled()
    const items = body().findAll('[role=menuitem]')
    const item = items.find((one) => one.text() === says)
    if (!item) throw new Error(`There is no "${says}" among ${items.map((one) => one.text()).join(', ')}`)
    const offers = items.map((one) => [one.text(), one.attributes('aria-disabled') === 'true'])
    await item.trigger('click')
    await settled()
    return offers
  }
  const answers = { 'home/added': { books: many('Added', 1) }, 'home/wanted': { books: many('Wanted', 1) }, 'taste/for-you': forYou }

  it('on Home moves it and takes it away', async () => {
    homeWith(['Added', 'Wanted'], answers)
    const { page } = await openAt('/')
    expect(await choose('Just added', 'Move down')).toEqual([
      ['Move up', true],
      ['Move down', false],
      ['Remove from Home', false],
    ])
    expect(names(page)).toEqual(['Want to read', 'Just added'])
    await choose('Just added', 'Move up')
    expect(names(page)).toEqual(['Just added', 'Want to read'])
    await choose('Just added', 'Remove from Home')
    expect(names(page)).toEqual(['Want to read'])
    expect(success).toHaveBeenCalledWith('“Just added” is no longer on Home. Arrange brings it back.')
    expect(document.activeElement).toBe(button(page, 'Arrange').element)
  })

  it('moves it past what has nothing to show', async () => {
    const { sent } = homeWith(['Wanted', 'Added', 'Audio', 'Authors'], {
      ...answers,
      'home/wanted': { books: [] },
      'home/authors': { books: many('Theirs', 1) },
      'taste/for-you': { from: 0, rows: [] },
    })
    const { page } = await openAt('/')
    expect(names(page)).toEqual(['Just added', 'Your authors'])
    expect(await choose('Just added', 'Move down')).toContainEqual(['Move up', true])
    expect(names(page)).toEqual(['Your authors', 'Just added'])
    expect(sent.at(-1)!.body).toEqual({ parts: ['Wanted', 'Audio', 'Authors', 'Added'] })
    expect(await choose('Just added', 'Move up')).toContainEqual(['Move down', true])
    expect(names(page)).toEqual(['Just added', 'Your authors'])
  })

  it('on Discover puts it on Home and takes it away again', async () => {
    const { sent } = homeWith(['Added'], answers)
    await openAt('/discover/for-you')
    expect(await choose('Short, for one evening', 'Show on Home')).toEqual([['Show on Home', false]])
    expect(await choose('Short, for one evening', 'Remove from Home')).toHaveLength(1)
    expect(sent.map(({ body }) => body)).toEqual([{ parts: ['Added', 'Short'] }, { parts: ['Added'] }])
  })
})
