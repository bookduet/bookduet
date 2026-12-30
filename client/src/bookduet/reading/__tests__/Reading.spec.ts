import { DOMWrapper, enableAutoUnmount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { MyReading, ReadBooks } from '@bookorbit/types'
import { api } from '@/lib/api'
import { button, choices, inEnglish, openAt, pick, press, serverWith, settled, shown, texts } from '../../__tests__/world'

type Said = (message: string, options?: { action: { label: string; onClick: () => void } }) => void
const { error, success, rate, user } = vi.hoisted(() => ({
  error: vi.fn<Said>(),
  success: vi.fn<Said>(),
  rate: vi.fn<(bookId: number, stars: number | null) => Promise<void>>(),
  user: { id: 2000 },
}))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('@/features/book/lib/personal-rating', () => ({ savePersonalRating: rate }))
vi.mock('vue-sonner', () => ({ toast: { error, success } }))

enableAutoUnmount(afterEach)
beforeEach(async () => {
  vi.clearAllMocks()
  rate.mockResolvedValue()
  vi.useFakeTimers({ now: new Date('2026-12-30T12:00:00'), toFake: ['Date'] })
  user.id++
  await inEnglish()
})
afterEach(() => void vi.useRealTimers())

const zone = `zone=${encodeURIComponent(Intl.DateTimeFormat().resolvedOptions().timeZone)}`
const genres = [{ id: 'science-fiction', name: 'Science fiction' }]
const bar = (on: string, finished: Record<string, number>, readMinutes = 0, heardMinutes = 0) => ({ on, finished, readMinutes, heardMinutes })
const reading: MyReading = {
  finished: 31,
  goal: 40,
  readMinutes: 92 * 60,
  heardMinutes: 122 * 60,
  streak: { now: 12, best: 31 },
  pagesAnHour: 42,
  bars: [bar('2026-01-01', { kindle: 1, here: 1 }), bar('2026-02-01', { kindle: 2 }), bar('2026-03-01', {})],
  genres: [{ name: 'science-fiction', minutes: 94 * 60 }, { minutes: 36 * 60 }],
  authors: [
    { name: 'Terry Pratchett', books: 6, minutes: 900 },
    { name: 'Andy Weir', books: 0, minutes: 540 },
  ],
  best: [
    { title: 'Dune', author: 'Frank Herbert', stars: 5, bookId: 7 },
    { title: 'Wool', author: 'Hugh Howey', stars: 4.5, key: 'wool' },
    { title: 'By name only', author: '', stars: 4 },
  ],
  sources: ['here', 'kindle', 'phone'],
}

describe('My reading', () => {
  const cards = (page: VueWrapper) => page.findAll('ul.grid-cols-2 li').map((card) => texts(card, 'span'))
  const card = (page: VueWrapper, name: string) => page.findAll('section').find((one) => one.get('h2').text() === name)!

  it('has a tab for each time, and opens this year', async () => {
    const { asked } = serverWith({
      'genres/en': genres,
      'reading/stats': reading,
      'reading/finished': { books: [], months: [], years: [], sources: [], count: 0 },
    })
    const { page, router } = await openAt('/my-reading')
    expect(page.get('h1').text()).toBe('My reading')
    expect(texts(page, 'nav a')).toEqual(['This week', 'This month', '2026', 'All years', 'Finished books'])
    expect(page.get('nav a[aria-current="page"]').text()).toBe('2026')
    expect(asked).toContain(`reading/stats?span=year&${zone}`)
    for (const [at, span] of ['week', 'month', 'year', 'all'].entries()) {
      await page.findAll('nav a')[at]!.trigger('click')
      await settled()
      expect(asked.at(-1)).toBe(`reading/stats?span=${span}&${zone}`)
    }
    await page.findAll('nav a')[4]!.trigger('click')
    await settled()
    expect(router.currentRoute.value.path).toBe('/my-reading/finished')
  })

  it('shows books, time, days in a row and the pace', async () => {
    const { all } = serverWith({ 'genres/en': genres, 'reading/stats': reading })
    const { page } = await openAt('/my-reading')
    expect(cards(page)).toEqual([
      ['31', 'books, 9 to go'],
      ['214 h', '92 h read, 122 h listened'],
      ['12 days', 'in a row, best 31'],
      ['42', 'pages an hour'],
    ])
    page.unmount()
    all['reading/stats'] = { ...reading, finished: 1, goal: 1, readMinutes: 20, heardMinutes: 0, streak: { now: 1, best: 1 }, pagesAnHour: undefined }
    expect(cards((await openAt('/my-reading')).page)).toEqual([
      ['1', 'book, goal met'],
      ['20 min', '20 min read, 0 min listened'],
      ['1 day', 'in a row, best 1'],
    ])
  })

  it('shows the books of each month by where they were read', async () => {
    serverWith({ 'genres/en': genres, 'reading/stats': reading })
    const { page } = await openAt('/my-reading')
    const bars = card(page, 'Books each month')
    expect(texts(bars, 'ul li')).toEqual(['BookDuet', 'Kindle'])
    expect(texts(bars, 'ol li > .sr-only')).toEqual(['January: BookDuet 1 book, Kindle 1 book', 'February: Kindle 2 books', 'March: nothing'])
    expect(texts(bars, 'ol li > :last-child')).toEqual(['J', 'F', 'M'])
    const heights = bars.findAll('ol li').map((one) => one.findAll('[style]').map((part) => part.attributes('style')))
    expect(heights).toEqual([['height: 50%;', 'height: 50%;'], ['height: 100%;'], []])
  })

  it('shows the time of each day in a week', async () => {
    const week = { ...reading, bars: [bar('2026-12-28', {}, 90, 0), bar('2026-12-29', { here: 1 }, 20, 40)] }
    serverWith({ 'genres/en': genres, 'reading/stats': week })
    const { page } = await openAt('/my-reading/week')
    const bars = card(page, 'Time each day')
    expect(texts(bars, 'ul li')).toEqual(['Read', 'Listened'])
    expect(texts(bars, 'ol li > .sr-only')).toEqual(['Monday, December 28: Read 2 h', 'Tuesday, December 29: Read 20 min, Listened 40 min'])
    expect(texts(bars, 'ol li > :last-child')).toEqual(['Mon', 'Tue'])
  })

  it('shows what was read, whom, and what the reader rated best', async () => {
    serverWith({ 'genres/en': genres, 'reading/stats': reading })
    const { page } = await openAt('/my-reading')
    expect(texts(card(page, 'What you read'), 'li')).toEqual(['Science fiction94 h', 'Other36 h'])
    expect(texts(card(page, 'Most read'), 'li')).toEqual(['Terry Pratchett6 books', 'Andy Weir9 h'])
    const best = card(page, 'Your best rated').findAll('li')
    expect(best.map((one) => one.text().replace(/\s+/g, ' '))).toEqual([
      expect.stringMatching(/Dune.*5 you$/) as string,
      expect.stringMatching(/Wool.*4\.5 you$/) as string,
      expect.stringMatching(/By name only.*4 you$/) as string,
    ])
    expect(best.map((one) => one.find('a').exists() && one.get('a').attributes('href'))).toEqual(['/book/7', '/discover/book/wool', false])
  })

  it('narrows it to one source, in the title row', async () => {
    const { asked } = serverWith({ 'genres/en': genres, 'reading/stats': reading })
    const { page, router } = await openAt('/my-reading')
    expect(page.get('[data-testid=page-title-row] select').attributes('aria-label')).toBe('Where it was read')
    expect(choices(page, 'Where it was read')).toEqual(['All sources', 'BookDuet', 'Kindle', 'Phone'])
    await pick(page, 'Where it was read', 'kindle')
    expect(asked.at(-1)).toBe(`reading/stats?span=year&${zone}&source=kindle`)
    expect(router.currentRoute.value.query).toEqual({ source: 'kindle' })
  })

  it('says how to fill it when there is nothing, and when there is no answer', async () => {
    const nothing = { ...reading, finished: 0, readMinutes: 0, heardMinutes: 0, genres: [], authors: [], best: [], sources: [] }
    const { all } = serverWith({ 'genres/en': genres, 'reading/stats': nothing })
    const { page } = await openAt('/my-reading')
    expect(page.get('[role=status]').text()).toMatch(/Nothing was read here yet\.\s*Bring my history/)
    expect(page.get('[role=status] a').attributes('href')).toBe('/my-history')
    page.unmount()
    all['reading/stats'] = { ...nothing, sources: ['kindle'] }
    const then = await openAt('/my-reading/week')
    expect(then.page.get('[role=status]').text()).toBe('Nothing was read in this time.')
    then.page.unmount()
    all['reading/stats'] = 500
    const broken = await openAt('/my-reading')
    all['reading/stats'] = reading
    await press(broken.page, 'Try again')
    expect(cards(broken.page)).toHaveLength(4)
  })
})

describe('Finished books', () => {
  const books: ReadBooks['books'] = [
    { title: 'Ананасная вода', author: 'Виктор Пелевин', source: 'here', on: '2026-12-18', minutes: 360, stars: 4, bookId: 3 },
    {
      title: 'The Martian',
      author: 'Andy Weir',
      source: 'kindle',
      on: '2026-12-02',
      minutes: 540,
      key: 'martian',
      past: 12,
      inHistory: { title: 'Martian, The', author: 'Weir' },
    },
    { title: 'Old one', author: '', source: 'said', on: '2025-11-03', minutes: 0, stars: 5, past: 13 },
    { title: 'Marked', author: 'Someone', source: 'here', minutes: 0, key: 'marked' },
  ]
  const finished: ReadBooks = {
    books,
    count: 4,
    months: [
      { month: '2026-12', books: 2 },
      { month: '2025-11', books: 1 },
      { month: '', books: 1 },
    ],
    years: [2026, 2025],
    sources: ['here', 'kindle', 'said'],
  }
  const open = () => openAt('/my-reading/finished')
  const rowOf = (page: VueWrapper, title: string) => page.findAll('section li').find((row) => row.text().includes(title))!
  const body = () => new DOMWrapper(document.body)
  const dialog = () => body().get('[role=dialog]')
  async function choose(page: VueWrapper, title: string, what: string) {
    await button(page, `More for ${title}`).trigger('keydown', { key: 'Enter' })
    await settled()
    const item = body()
      .findAll('[role=menuitem]')
      .find((one) => one.text() === what)
    if (!item) throw new Error(`There is no "${what}" among ${texts(body(), '[role=menuitem]').join(', ')}`)
    await item.trigger('click')
    await settled()
  }

  it('are under their months, with the day, the source, the time and the stars', async () => {
    serverWith({ 'reading/finished': finished })
    const { page } = await open()
    expect(texts(page, 'section h2')).toEqual(['December, 2 books', 'November 2025, 1 book', 'No date, 1 book'])
    expect(rowOf(page, 'Ананасная вода').text()).toMatch(/Виктор Пелевин\s*December 18\s*BookDuet, 6 h/)
    expect(rowOf(page, 'Ананасная вода').get('a').attributes('href')).toBe('/book/3')
    expect(rowOf(page, 'The Martian').text()).toMatch(/Andy Weir\. Not in your library\s*December 2\s*Kindle, 9 h\s*Rate/)
    expect(rowOf(page, 'The Martian').get('a').attributes('href')).toBe('/discover/book/martian')
    expect(rowOf(page, 'Old one').text()).toMatch(/Not in your library\s*November 3, 2025\s*Added by you/)
    expect(rowOf(page, 'Old one').find('a').exists()).toBe(false)
    expect(rowOf(page, 'Marked').text()).toContain('No date')
    expect(rowOf(page, 'Marked').text()).not.toContain('Rate')
  })

  it('are found by name, year and source', async () => {
    const { asked, all } = serverWith({ 'reading/finished': finished })
    const { page } = await open()
    expect(choices(page, 'Year')).toEqual(['All years', '2026', '2025'])
    expect(choices(page, 'Where it was read')).toEqual(['All sources', 'BookDuet', 'Kindle', 'Added by you'])
    await pick(page, 'Year', '2026')
    await pick(page, 'Where it was read', 'kindle')
    all['reading/finished'] = { ...finished, books: [], months: [], count: 0 }
    await page.get('input[aria-label="Find a book"]').setValue('marti')
    await vi.waitFor(() => expect(asked.at(-1)).toBe(`reading/finished?${zone}&text=marti&year=2026&source=kindle`))
    await settled()
    expect(page.get('[role=status]').text()).toBe('No book fits.')
    page.unmount()
    expect((await open()).page.get('[role=status]').text()).toBe('No finished books yet.')
  })

  it('come a page at a time', async () => {
    const first = { ...finished, books: books.slice(0, 2) }
    serverWith({ 'reading/finished': first, [`reading/finished?${zone}&skip=2`]: { ...finished, books: books.slice(2) } })
    const { page } = await open()
    expect(texts(page, 'section h2')).toEqual(['December, 2 books'])
    await press(page, 'Show more (2 of 4)')
    expect(texts(page, 'section h2')).toHaveLength(3)
    expect(texts(page, 'button').join()).not.toContain('Show more')
  })

  it('are rated: one of the library there, another in its history', async () => {
    const { sent, all } = serverWith({ 'reading/finished': finished })
    const { page } = await open()
    await rowOf(page, 'Ананасная вода').get('[data-rating="5"]').trigger('click')
    await settled()
    expect(rate).toHaveBeenCalledWith(3, 5)
    expect(sent).toEqual([])

    await press(rowOf(page, 'The Martian'), 'Rate')
    await rowOf(page, 'The Martian').get('[data-rating="4"]').trigger('click')
    await settled()
    expect(sent).toEqual([{ path: 'reading/finished/12', method: 'PUT', body: { stars: 4 } }])

    all['PUT reading/finished/13'] = 500
    await rowOf(page, 'Old one').get('[data-rating="3"]').trigger('click')
    await settled()
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('get another day, or none', async () => {
    const { sent } = serverWith({ 'reading/finished': finished })
    const { page } = await open()
    await choose(page, 'The Martian', 'Correct the date')
    expect(dialog().text()).toContain('The Martian, Andy Weir')
    const day = dialog().get<HTMLInputElement>('input[type=date]')
    expect(day.element.value).toBe('2026-12-02')
    expect(day.attributes('max')).toBe('2026-12-30')
    await day.setValue('2026-11-30')
    await dialog().get('form').trigger('submit')
    await settled()
    expect(sent.at(-1)!.body).toEqual({ finishedOn: '2026-11-30' })
    expect(body().find('[role=dialog]').exists()).toBe(false)

    await choose(page, 'The Martian', 'Correct the date')
    await dialog().get('input[type=date]').setValue('')
    await dialog().get('form').trigger('submit')
    await settled()
    expect(sent.at(-1)!.body).toEqual({ finishedOn: null })
  })

  it('become another book', async () => {
    const { sent, asked } = serverWith({
      'reading/finished': finished,
      search: { books: [shown('hail', 'Project Hail Mary'), shown('m2', 'The Martian')] },
    })
    const { page } = await open()
    await choose(page, 'The Martian', 'This is another book')
    expect(asked.at(-1)).toBe('search?text=Martian%2C+The')
    expect(dialog().text()).toContain('Martian, The, Weir')
    expect(button(dialog(), 'Save').attributes('disabled')).toBeDefined()
    await dialog().get('input[type=radio][value=hail]').setValue()
    await dialog().get('form').trigger('submit')
    await settled()
    expect(sent).toEqual([{ path: 'reading/finished/12', method: 'PUT', body: { key: 'hail' } }])
  })

  it('stop counting when somebody else read them, until that is taken back', async () => {
    const { sent } = serverWith({ 'reading/finished': finished })
    const { page } = await open()
    await choose(page, 'The Martian', "I didn't read this")
    expect(sent.at(-1)!.body).toEqual({ counts: false })
    expect(success).toHaveBeenCalledWith('The Martian no longer counts.', expect.anything())
    success.mock.calls[0]![1]!.action.onClick()
    await settled()
    expect(sent.at(-1)!.body).toEqual({ counts: true })
  })

  it('offer only to open a book of the library, as it is changed there', async () => {
    serverWith({ 'reading/finished': finished })
    const { page } = await open()
    await button(page, 'More for Ананасная вода').trigger('keydown', { key: 'Enter' })
    await settled()
    expect(texts(body(), '[role=menuitem]')).toEqual(['Open the book to change it'])
  })

  describe('read elsewhere', () => {
    const add = async () => {
      const world = serverWith({ 'reading/finished': finished, search: { books: [shown('dune', 'Dune', { author: 'Frank Herbert', year: 1965 })] } })
      const { page } = await open()
      await press(page, 'Add a book I read elsewhere')
      return world
    }

    it('are found, with a day and stars', async () => {
      const { sent, asked } = await add()
      expect(button(dialog(), 'Add').attributes('disabled')).toBeDefined()
      await dialog().get('input[type=search]').setValue('dune')
      await vi.waitFor(() => expect(asked.at(-1)).toBe('search?text=dune'))
      await settled()
      expect(texts(dialog(), 'label:has(input[type=radio])')).toEqual([expect.stringMatching(/Dune.*Frank Herbert, 1965/) as string])
      await dialog().get('input[type=radio]').setValue()
      expect(dialog().find('input[aria-label=Author]').exists()).toBe(false)
      await dialog().get('input[type=date]').setValue('2026-05-01')
      await dialog().get('[data-rating="5"]').trigger('click')
      await dialog().get('form').trigger('submit')
      await settled()
      expect(sent).toEqual([{ path: 'reading/finished', method: 'POST', body: { key: 'dune', finishedOn: '2026-05-01', stars: 5 } }])
      expect(success).toHaveBeenCalledWith('Dune is among your finished books.')
      expect(body().find('[role=dialog]').exists()).toBe(false)
    })

    it('are taken by their name when nobody knows them', async () => {
      const { sent, all } = await add()
      all.search = { books: [] }
      await dialog().get('input[type=search]').setValue(' My own zine ')
      await vi.waitFor(() => expect(dialog().text()).toContain('Nothing found.'))
      await dialog().get('input[aria-label=Author]').setValue('A friend')
      all['POST reading/finished'] = 500
      await dialog().get('form').trigger('submit')
      await settled()
      expect(dialog().get('[role=alert]').text()).toBe("That wasn't saved. Try again.")
      all['POST reading/finished'] = {}
      await dialog().get('form').trigger('submit')
      await settled()
      expect(sent.at(-1)!.body).toEqual({ title: 'My own zine', author: 'A friend', finishedOn: null, stars: null })
    })
  })
})
