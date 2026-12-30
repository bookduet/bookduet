import { enableAutoUnmount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { BestsellerList, BookPage } from '@bookorbit/types'
import { activateI18nLocale, loadLocaleMessages } from '@/i18n'
import { api } from '@/lib/api'
import { openAt, serverWith, shown } from './world'

const { failure, user } = vi.hoisted(() => ({ failure: vi.fn<(message: string) => void>(), user: { id: 0 } }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('vue-sonner', () => ({ toast: { error: failure } }))

const genres = [
  { id: 'fantasy', name: 'Fantasy' },
  { id: 'science-fiction', name: 'Science fiction' },
  { id: 'poetry', name: 'Poetry' },
]
const list = (id: string, name: string, books: BestsellerList['books'], audio = false): BestsellerList => ({
  id,
  name,
  updatedAt: Date.UTC(2026, 11, 30, 6),
  audio,
  books,
})

const texts = (page: VueWrapper, selector: string) => page.findAll(selector).map((one) => one.text())
const choices = (page: VueWrapper, label: string) => texts(page, `select[aria-label="${label}"] option`)
const pick = async (page: VueWrapper, label: string, value: string) => {
  await page.get(`select[aria-label="${label}"]`).setValue(value)
  await flushPromises()
}
const press = async (page: VueWrapper, name: string) => {
  const found = page.findAll('button').find((one) => one.text() === name)
  if (!found) throw new Error(`There is no "${name}" among ${texts(page, 'button').join(', ')}`)
  await found.trigger('click')
  await flushPromises()
}

enableAutoUnmount(afterEach)

beforeEach(async () => {
  localStorage.clear()
  window.dispatchEvent(new StorageEvent('storage', { storageArea: localStorage }))
  failure.mockClear()
  user.id++
  await loadLocaleMessages('en')
  activateI18nLocale('en')
})

describe('The bestsellers', () => {
  const books = [
    { ...shown('mary', 'Project Hail Mary', { score: 4.5, ratings: 980_000, genres: ['science-fiction'] }), place: 4 },
    { ...shown('dune', 'Dune', { score: 4.3, ratings: 1_500_000, genres: ['science-fiction'], bookId: 7, state: 'Read' }), place: 11 },
    { ...shown('wool', 'Wool', { score: 4.2, ratings: 190_000, bookId: 8, state: 'Yours' }), place: 7 },
    { ...shown('new', 'A new novel', { genres: ['fantasy'] }), place: 2 },
    { ...shown('dull', 'A dull one', { score: 3, ratings: 900, mark: 'Never' }), place: 20 },
  ]
  const answers = () => ({
    'genres/en': genres,
    bestsellers: {
      country: 'GB',
      isAll: true,
      lists: [
        list('apple', 'Apple Books', books),
        list('nyt', 'New York Times', [{ ...shown('other', 'Another one', { score: 4 }), place: 1 }]),
        list('heard', 'Apple Audiobooks', [{ ...shown('told', 'A told one', { score: 4, audio: true }), place: 1 }], true),
      ],
    },
  })
  const rows = (page: VueWrapper) => texts(page, 'tbody tr td:nth-child(3) a')

  it('has a tab for each kind and begins with the bestsellers', async () => {
    serverWith(answers())
    const { page, router } = await openAt('/discover')
    expect(router.currentRoute.value.name).toBe('bookduet-bestsellers')
    expect(texts(page, 'nav a')).toEqual(['Bestsellers', 'Best rated', 'Authors', 'Free books'])
    expect(page.get('nav a[aria-current="page"]').text()).toBe('Bestsellers')
  })

  it('shows the score, the place in the shop and what the reader has', async () => {
    serverWith(answers())
    const { page } = await openAt('/discover/bestsellers')
    expect(texts(page, 'thead th')).toEqual(['Number', 'Cover', 'Book', 'Score', 'In the shop', 'Yours'])
    const [mary, dune] = page.findAll('tbody tr')
    expect(mary!.findAll('td').map((one) => one.text())).toEqual([
      '1',
      '',
      expect.stringContaining('Author of Project Hail Mary') as string,
      expect.stringMatching(/4\.5 out of 5, 980,000 ratings.*4\.5.*980K/) as string,
      '4th',
      'Get',
    ])
    expect(mary!.get('td:last-child a').attributes()).toMatchObject({ href: '/discover/book/mary', 'aria-label': 'Get: Project Hail Mary' })
    expect(dune!.findAll('td').at(-1)!.text()).toBe('Read')
    expect(dune!.findAll('td').at(-2)!.text()).toBe('11th')
    expect(dune!.get('td:nth-child(3) a').attributes('href')).toBe('/book/7')
    expect(page.text()).toMatch(/Apple Books\. Updated .*2026/)
  })

  it('puts those nobody rated apart, without a number', async () => {
    serverWith(answers())
    const { page } = await openAt('/discover/bestsellers')
    const last = page.findAll('tbody')[1]!
    expect(last.get('th').text()).toBe('Nobody has rated these yet')
    expect(last.findAll('td').map((one) => one.text())).toEqual([
      '',
      '',
      expect.stringContaining('A new novel') as string,
      'No ratings yet',
      '2nd',
      'Get',
    ])
  })

  it('offers the lists, the countries, the genres that are there, and audiobooks', async () => {
    const { asked } = serverWith(answers())
    const { page } = await openAt('/discover/bestsellers')
    expect(choices(page, 'List')).toEqual(['Apple Books', 'New York Times'])
    expect(choices(page, 'Genre')).toEqual(['All genres', 'Fantasy', 'Science fiction'])
    expect(choices(page, 'Books or audiobooks')).toEqual(['Books', 'Audiobooks'])

    await pick(page, 'Genre', 'science-fiction')
    expect(rows(page)).toEqual(['Project Hail Mary', 'Dune'])
    await pick(page, 'Genre', '')
    await pick(page, 'List', 'nyt')
    expect(rows(page)).toEqual(['Another one'])
    await pick(page, 'Books or audiobooks', 'true')
    expect(rows(page)).toEqual(['A told one'])
    expect(page.text()).toContain('Apple Audiobooks')
    await pick(page, 'Country', 'DE')
    expect(asked).toContain('bestsellers?country=DE')
  })

  it('hides what was read, and keeps doing so', async () => {
    serverWith(answers())
    const { page } = await openAt('/discover/bestsellers')
    await page.get('input[type=checkbox]').setValue(true)
    expect(rows(page)).toEqual(['Project Hail Mary', 'Wool', 'A dull one', 'A new novel'])
    page.unmount()
    const again = await openAt('/discover/bestsellers')
    expect(rows(again.page)).not.toContain('Dune')
  })

  it('says when the shop has no list or the server no answer', async () => {
    const { all } = serverWith({ ...answers(), bestsellers: { country: 'GB', lists: [], isAll: true } })
    const none = await openAt('/discover/bestsellers')
    expect(none.page.text()).toContain('This shop has no such list for this country.')
    all.bestsellers = 500
    const { page } = await openAt('/discover/bestsellers')
    expect(page.get('[role=alert]').text()).toContain('The server has no answer right now.')
    all.bestsellers = answers().bestsellers
    await press(page, 'Try again')
    expect(rows(page)).toContain('Dune')
  })

  it('shows no scores when ratings are off', async () => {
    serverWith({ ...answers(), choice: { showsRatings: false, country: null } })
    const { page } = await openAt('/discover/bestsellers')
    expect(texts(page, 'thead th')).toEqual(['Number', 'Cover', 'Book', 'In the shop', 'Yours'])
    expect(rows(page)).toEqual(['A new novel', 'Project Hail Mary', 'Wool', 'Dune', 'A dull one'])
    expect(page.text()).not.toMatch(/4\.5|No ratings yet|Nobody has rated/)
  })

  it('says when the shops did not answer in time, which is not the same as no list', async () => {
    const { all } = serverWith({ ...answers(), bestsellers: { country: 'GB', lists: [], isAll: false } })
    const { page } = await openAt('/discover/bestsellers')
    expect(page.text()).toContain("A shop hasn't answered yet.")
    expect(page.text()).not.toContain('This shop has no such list')
    all.bestsellers = answers().bestsellers
    await press(page, 'Try again')
    expect(rows(page)).toContain('Dune')
  })

  it('tells the server the country of the browser when nobody did', async () => {
    const { sent } = serverWith({ ...answers(), choice: { showsRatings: true, country: null } })
    await openAt('/discover/bestsellers')
    expect(sent).toEqual([{ path: 'choice', method: 'PUT', body: { country: 'US' } }])
  })

  it('says which the reader never wants', async () => {
    serverWith(answers())
    const { page } = await openAt('/discover/bestsellers')
    const dull = page.findAll('tbody tr').find((row) => row.text().includes('A dull one'))!
    expect(dull.findAll('td').at(-1)!.text()).toBe('Not for me')
  })

  it('begins with the country of the phone, and offers every country', async () => {
    const { asked } = serverWith({ ...answers(), choice: { showsRatings: true, country: 'RU' } })
    const { page } = await openAt('/discover/bestsellers')
    expect(asked.filter((path) => path.startsWith('bestsellers'))).toEqual(['bestsellers?country=RU'])
    expect(choices(page, 'Country')).toEqual(expect.arrayContaining(['Russia', 'United Kingdom', 'Iceland']))
    await pick(page, 'Country', 'IS')
    page.unmount()
    await openAt('/discover/bestsellers')
    expect(asked.at(-1)).toBe('bestsellers?country=IS')
  })
})

describe('The best rated', () => {
  const best = {
    count: 3,
    books: [
      shown('mary', 'Project Hail Mary', { score: 4.5, ratings: 980_000 }),
      shown('hobbit', 'The Hobbit', { score: 4.4, ratings: 2_100_000, bookId: 3, state: 'Reading' }),
    ],
  }
  const titles = (page: VueWrapper) => texts(page, 'li a > span:nth-child(2)')

  it('shows each with its score and what the reader has', async () => {
    const { asked } = serverWith({ 'genres/en': genres, best })
    const { page } = await openAt('/discover/best')
    expect(asked).toContain('best?atLeast=100')
    expect(titles(page)).toEqual(['Project Hail Mary', 'The Hobbit'])
    const [mary, hobbit] = page.findAll('li a')
    expect(mary!.text()).toMatch(/4\.5.*980K.*Get/)
    expect(mary!.attributes('href')).toBe('/discover/book/mary')
    expect(hobbit!.text()).toMatch(/4\.4.*2\.1M.*Reading/)
    expect(hobbit!.attributes('href')).toBe('/book/3')
    expect(page.get('[role=status]').text()).toBe('3 books')
  })

  it('asks for the genre, language, score, number of ratings and whose', async () => {
    const { asked } = serverWith({ 'genres/en': genres, best })
    const { page, router } = await openAt('/discover/best')
    expect(texts(page, '[aria-label=Genre] button')).toEqual(['Science fiction', 'Fantasy', 'All genres...'])
    await press(page, 'All genres...')
    await press(page, 'Poetry')
    await press(page, 'Fewer genres')
    expect(page.get('[aria-label=Genre] [aria-pressed=true]').text()).toBe('Poetry')
    await pick(page, 'Language', 'ru')
    await pick(page, 'Score', '4')
    await pick(page, 'Number of ratings', '1000')
    await press(page, 'My library')
    expect(asked.at(-1)).toBe('best?genre=poetry&languages=ru&above=4&atLeast=1000&mine=true')
    expect(router.currentRoute.value.query).toEqual({ genre: 'poetry', language: 'ru', above: '4', atLeast: '1000', mine: 'true' })
    expect(choices(page, 'Score')).toEqual(['Any score', '3.5 and up', '4 and up', '4.2 and up', '4.5 and up'])
    expect(choices(page, 'Number of ratings')).toEqual([
      'Any number of ratings',
      '100 ratings or more',
      '1,000 ratings or more',
      '10,000 ratings or more',
    ])
    await pick(page, 'Number of ratings', '')
    expect(asked.at(-1)).not.toContain('atLeast')
    await press(page, 'Poetry')
    await press(page, 'Everything')
    expect(asked.at(-1)).toBe('best?languages=ru&above=4')
  })

  it('shows more, none twice', async () => {
    serverWith({
      'genres/en': genres,
      best,
      'best?atLeast=100&skip=2': { count: 3, books: [best.books[1], shown('wool', 'Wool')] },
    })
    const { page } = await openAt('/discover/best')
    await press(page, 'Show more (2 of 3)')
    expect(titles(page)).toEqual(['Project Hail Mary', 'The Hobbit', 'Wool'])
    expect(texts(page, 'button').join()).not.toContain('Show more')
  })

  it('goes on behind those that came twice, and ends when nothing comes', async () => {
    const { asked } = serverWith({
      'genres/en': genres,
      best: { ...best, count: 9 },
      'best?atLeast=100&skip=2': { count: 9, books: [best.books[0]] },
      'best?atLeast=100&skip=3': { count: 9, books: [] },
    })
    const { page } = await openAt('/discover/best')
    await press(page, 'Show more (2 of 9)')
    await press(page, 'Show more (2 of 9)')
    expect(asked.at(-1)).toBe('best?atLeast=100&skip=3')
    expect(texts(page, 'button').join()).not.toContain('Show more')
  })

  it('shows free ones apart, however few rated them', async () => {
    const { asked } = serverWith({ 'genres/en': genres, best: { count: 0, books: [] } })
    const { page } = await openAt('/discover/free')
    expect(asked).toContain('best?free=true')
    expect(page.text()).toContain('Books out of copyright that anyone may keep')
    expect(page.get('[role=status]').text()).toBe('No book fits.')
  })
})

describe('The authors', () => {
  it('are in order with their books, score and page', async () => {
    const authors = [{ name: 'Frank Herbert', books: 12, score: 4.2, ratings: 2_000_000 }]
    const { asked } = serverWith({ 'genres/en': genres, authors: { authors }, author: { books: [shown('dune', 'Dune')] } })
    const { page, router } = await openAt('/discover/authors')
    expect(page.get('ol li').text()).toMatch(/1.*Frank Herbert.*12 books.*4\.2.*2M/)
    expect(page.find('select[aria-label=Score]').exists()).toBe(false)
    await press(page, 'My library')
    expect(asked.at(-1)).toBe('authors?mine=true')

    await page.get('ol a').trigger('click')
    await vi.dynamicImportSettled()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/discover/author/Frank%20Herbert')
    expect(asked.at(-1)).toBe('author?name=Frank%20Herbert')
    expect(page.text()).toContain('Dune')
  })
})

describe('A book one does not have', () => {
  const book = shown('ol/mary', 'Project Hail Mary', { author: 'Andy Weir', year: 2021, minutes: 970, score: 4.5, ratings: 980_000 })
  const site = (id: string, name: string, value: number, ratings: number, ours: number, address?: string) => ({
    id,
    name,
    value,
    outOf: 5,
    ratings,
    ours,
    address,
  })
  const whole: BookPage = {
    book,
    text: 'A lone astronaut wakes up on a ship.',
    genres: [genres[1]!],
    pages: 476,
    ratings: {
      score: 4.5,
      ratings: 980_000,
      sources: [site('goodreads', 'Goodreads', 4.5, 850_000, 4.5, 'https://goodreads.example/1'), site('livelib', 'LiveLib', 4.6, 39_000, 4.45)],
    },
    alike: [shown('dune', 'Dune', { score: 4.3, ratings: 1_500_000, bookId: 7, state: 'Read' })],
  }
  const at = `books/${encodeURIComponent(book.key)}`
  const offers = [
    { name: 'Kobo', address: 'https://kobo.example/1', audio: false, isFree: false, price: '£4.99', rights: 'KeptIfUnprotected' },
    { name: 'LibriVox', address: 'https://librivox.example/1', audio: true, isFree: true, rights: 'Kept' },
  ]
  const answers = { [at]: whole, [`${at}/offers`]: { offers, isAll: true } }
  const open = () => openAt(`/discover/book/${encodeURIComponent(book.key)}`)

  it('says what it is', async () => {
    serverWith(answers)
    const { page } = await open()
    const section = page.get('section[aria-label="Project Hail Mary"]')
    expect(section.text()).toContain('Andy Weir')
    expect(section.text()).toContain('2021 · 476 pages · 16 hours to listen')
    expect(section.text()).toMatch(/4\.5.*980K ratings/)
    expect(section.text()).toContain('Science fiction')
    expect(section.text()).toContain('A lone astronaut wakes up on a ship.')
  })

  it('says what each site gives, in its numbers and on our scale', async () => {
    serverWith(answers)
    const { page } = await open()
    const card = page.get('section[aria-labelledby=bookduet-ratings]')
    expect(card.get('h2').text()).toMatch(/^Ratings\s*980,000 from 2 places$/)
    expect(texts(page, 'section[aria-labelledby=bookduet-ratings] li')).toEqual([
      expect.stringMatching(/^Goodreads\s*gives 4\.5 of 5, 850K\s*4\.5$/) as string,
      expect.stringMatching(/^LiveLib\s*gives 4\.6 of 5, 39K\s*4\.5$/) as string,
    ])
    expect(card.get('a').attributes('href')).toBe('https://goodreads.example/1')
    expect(card.text()).toContain('Some sites rate higher than others')
  })

  it('says where to get it, in the chosen country', async () => {
    const { asked } = serverWith(answers)
    const { page } = await open()
    const rows = page.findAll('section[aria-labelledby=bookduet-offers] li')
    expect(rows.map((row) => row.findAll('span,a').map((one) => one.text()))).toEqual([
      ['Kobo', 'E-book, may be copy protected', '£4.99', 'Open'],
      ['LibriVox', 'Audiobook, yours to keep', 'Free', 'Open'],
    ])
    expect(rows[0]!.get('a').attributes('href')).toBe('https://kobo.example/1')
    await pick(page, 'Country', 'US')
    expect(asked.at(-1)).toBe(`${at}/offers?country=US`)
  })

  it('says when a shop did not answer', async () => {
    const { all } = serverWith({ ...answers, [`${at}/offers`]: { offers: [], isAll: false } })
    const card = async () => (await open()).page.get('section[aria-labelledby=bookduet-offers]').text()
    expect(await card()).toContain("A shop hasn't answered yet.")
    all[`${at}/offers`] = { offers: [], isAll: true }
    expect(await card()).not.toContain("A shop hasn't answered yet.")
  })

  it('shows more like it', async () => {
    serverWith(answers)
    const { page } = await open()
    expect(page.get('section[aria-labelledby=bookduet-alike] li').text()).toMatch(/Dune.*4\.3.*1\.5M.*Read/)
  })

  it('takes what the reader says of it, and takes it back', async () => {
    const { sent, all } = serverWith({ ...answers, [`${at}/mark`]: {} })
    const { page } = await open()
    const pressed = () => texts(page, '[aria-label=Yours] [aria-pressed=true]')
    expect(texts(page, '[aria-label=Yours] button')).toEqual(['Want to read', 'Already read', 'Not for me'])
    await press(page, 'Want to read')
    expect(pressed()).toEqual(['Want to read'])
    await press(page, 'Not for me')
    expect(pressed()).toEqual(['Not for me'])
    await press(page, 'Not for me')
    expect(pressed()).toEqual([])
    expect(sent.map(({ path, method, body }) => [path, method, body])).toEqual([
      [`${at}/mark`, 'PUT', { mark: 'Want' }],
      [`${at}/mark`, 'PUT', { mark: 'Never' }],
      [`${at}/mark`, 'PUT', { mark: null }],
    ])
    all[`${at}/mark`] = 500
    await press(page, 'Already read')
    expect(pressed()).toEqual([])
    expect(failure).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('leads to the library when it is there, and says when there is no such book', async () => {
    const { all } = serverWith({ ...answers, [at]: { ...whole, book: { ...book, bookId: 5, state: 'Yours' }, ratings: null, alike: [] } })
    const { page } = await open()
    expect(
      page
        .findAll('a')
        .find((one) => one.text() === 'Open in the library')!
        .attributes('href'),
    ).toBe('/book/5')
    expect(page.find('[aria-label=Yours]').exists()).toBe(false)
    expect(page.get('section[aria-labelledby=bookduet-ratings]').text()).toContain('No ratings yet')
    all[at] = 404
    const missing = await open()
    expect(missing.page.get('[role=alert]').text()).toBe('There is no such book.')
  })
})
