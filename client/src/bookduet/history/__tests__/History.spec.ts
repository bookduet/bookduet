import { DOMWrapper, enableAutoUnmount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { BroughtHistory, HistoryBook, HistoryDetails, HistoryOutcome, HistoryTable } from '@bookorbit/types'
import { api } from '@/lib/api'
import { button, choices, inEnglish, openAt, pick, press, serverWith, settled, shown, texts } from '../../__tests__/world'

const { error, success, user, rights } = vi.hoisted(() => ({
  error: vi.fn<(message: string) => void>(),
  success: vi.fn<(message: string) => void>(),
  user: { id: 3000 },
  rights: { all: true },
}))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('@/features/auth/composables/usePermissions', () => ({ usePermissions: () => ({ hasPermission: () => rights.all }) }))
vi.mock('vue-sonner', () => ({ toast: { error, success } }))

enableAutoUnmount(afterEach)
beforeEach(async () => {
  vi.clearAllMocks()
  rights.all = true
  user.id++
  await inEnglish()
})

const body = () => new DOMWrapper(document.body)
const dialog = () => body().get('[role=dialog]')
const submit = async () => {
  await dialog().get('form').trigger('submit')
  await settled()
}
const kindle: BroughtHistory = { id: 4, format: 'kindle', name: 'Kindle.zip', at: 0, isDone: true, isFromPhone: false, books: 412, counting: 251 }

describe('Bring my history', () => {
  const open = () => openAt('/my-history')
  const card = (page: VueWrapper, name: string) => page.findAll('li').find((one) => one.find('h2').exists() && one.get('h2').text() === name)!
  const file = new File(['a'], 'Kindle.zip')
  async function drop(what: File | null) {
    const event = new Event('drop', { bubbles: true, cancelable: true })
    Object.assign(event, { dataTransfer: { types: what ? ['Files'] : ['text/plain'], files: what ? [what] : [] } })
    window.dispatchEvent(event)
    await settled()
    return event
  }

  it('has a place for a file, a card for each service, and says who sees it', async () => {
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    expect(page.get('h1').text()).toBe('Bring my history')
    const place = page.get('section[aria-labelledby=bookduet-drop-here]').text()
    expect(place).toContain('Drop your file here')
    expect(place).toContain('Kindle.zip, a Goodreads or StoryGraph file, My Clippings.txt or any CSV')
    expect(page.findAll('ul > li').map((one) => [one.get('h2').text(), one.get('p').text(), one.get('button, a').text()])).toEqual([
      ['Kindle and Audible', 'Amazon sends your data as a file, in days', 'How'],
      ['Goodreads', 'Export file from their site', 'How'],
      ['StoryGraph', 'Export file from their site', 'How'],
      ['LiveLib', 'A table of your books', 'How'],
      ['FantLab', 'Your public profile name', 'Type it'],
      ['Hardcover', 'Books and ratings', 'Sign in'],
      ['Audiobookshelf or Calibre', 'From a server of yours', 'Connect'],
    ])
    expect(card(page, 'Audiobookshelf or Calibre').get('a').attributes('href')).toBe('/settings/maintenance')
    expect(page.text()).toContain('It is kept on this server, for you only. Other people on this server do not see it.')
    expect(page.text()).not.toContain('Here already')
  })

  it('says what came from the phone, and where it is', async () => {
    const fromPhone = { ...kindle, isFromPhone: true }
    const { all } = serverWith({ history: { histories: [fromPhone, { ...kindle, id: 5 }] } })
    const { page, router } = await open()
    expect(card(page, 'From the app').get('p').text()).toBe('412 books came from your phone')
    expect(card(page, 'From the app').get('a').attributes('href')).toBe('/my-history/4')

    all.history = { histories: [fromPhone, { ...fromPhone, id: 6, format: 'goodreads', books: 1 }] }
    await router.push('/')
    await router.push('/my-history')
    await settled()
    expect(card(page, 'From the app').get('p').text()).toBe('413 books came from your phone')
    // There are more than one, and all of them are on this page.
    await press(card(page, 'From the app') as unknown as VueWrapper, 'See: From the app')
    expect(document.activeElement?.textContent).toBe('Here already')
  })

  it('offers another server only to who may connect it', async () => {
    rights.all = false
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    expect(page.text()).not.toContain('Audiobookshelf or Calibre')
  })

  it('takes a file that is dropped anywhere, and goes on to what counts', async () => {
    const { sent } = serverWith({ history: { histories: [] }, 'POST history/files': { histories: [9, 10] } })
    const { page, router } = await open()
    window.dispatchEvent(Object.assign(new Event('dragover', { cancelable: true }), { dataTransfer: { types: ['Files'] } }))
    await settled()
    expect(page.get('section[aria-labelledby=bookduet-drop-here]').classes()).toContain('border-primary')
    expect((await drop(file)).defaultPrevented).toBe(true)
    expect(sent).toEqual([{ path: 'history/files', method: 'POST', body: { file } }])
    expect(router.currentRoute.value.fullPath).toBe('/my-history/9?next=10')
  })

  it('leaves alone what is not a file', async () => {
    const { sent } = serverWith({ history: { histories: [] } })
    await open()
    expect((await drop(null)).defaultPrevented).toBe(false)
    expect(sent).toEqual([])
  })

  it('takes a file that is chosen', async () => {
    serverWith({ history: { histories: [] }, 'POST history/files': { histories: [9] } })
    const { page, router } = await open()
    const picker = page.get<HTMLInputElement>('input[type=file]')
    const opened = vi.spyOn(picker.element, 'click')
    await press(page, 'Choose a file')
    expect(opened).toHaveBeenCalled()
    Object.defineProperty(picker.element, 'files', { value: [file] })
    await picker.trigger('change')
    await settled()
    expect(router.currentRoute.value.fullPath).toBe('/my-history/9')
  })

  it.each([
    ['not-a-history', 'No books were found in this file.'],
    ['empty', 'There are no books in it.'],
    ['damaged', "The file can't be opened."],
    ['something new', 'The server has no answer right now.'],
  ])('says what is wrong with a file: %s', async (errorCode, says) => {
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    vi.mocked(api).mockResolvedValueOnce(Response.json({ errorCode }, { status: 422 }))
    await drop(file)
    expect(page.get('[role=alert]').text()).toContain(says)
  })

  it('says so when a file is too large for what is before the server', async () => {
    serverWith({ history: { histories: [] }, 'POST history/files': 413 })
    const { page } = await open()
    await drop(file)
    expect(page.get('[role=alert]').text()).toBe('The file is too large for this server.')
  })

  it('shows how to get the file, on the Amazon of the country', async () => {
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    await press(page, 'How to get the file: Kindle and Audible')
    expect(dialog().text()).toContain('It takes days, or up to a month.')
    expect(texts(dialog(), 'ol li')).toHaveLength(4)
    const link = () => dialog().get('a').attributes('href')
    expect(link()).toContain('https://www.amazon.co.uk/')
    await dialog().get('select').setValue('amazon.de')
    expect(link()).toContain('https://www.amazon.de/')
    const opened = vi.spyOn(page.get<HTMLInputElement>('input[type=file]').element, 'click')
    await submit()
    expect(opened).toHaveBeenCalled()
  })

  it.each([
    ['Goodreads', 3, 'https://www.goodreads.com/review/import'],
    ['StoryGraph', 3, 'https://app.thestorygraph.com/user-export'],
    ['LiveLib', 2, null],
  ])('shows how to get it from %s', async (name, steps, href) => {
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    await press(page, `How to get the file: ${name}`)
    expect(texts(dialog(), 'ol li')).toHaveLength(steps)
    expect(dialog().find('a').exists() ? dialog().get('a').attributes('href') : null).toBe(href)
  })

  it('finds a profile on FantLab and brings it once the reader says it is theirs', async () => {
    const { asked, sent } = serverWith({
      history: { histories: [] },
      'history/accounts/fantlab': { id: '77', name: 'Reader', books: 120 },
      'POST history/accounts/fantlab': { histories: [5] },
    })
    const { page, router } = await open()
    await press(page, 'Type it: FantLab')
    expect(button(dialog(), 'Find').attributes('disabled')).toBeDefined()
    await dialog().get('input').setValue('Reader')
    await submit()
    expect(asked.at(-1)).toBe('history/accounts/fantlab?name=Reader')
    expect(dialog().get('[role=status]').text()).toBe('Reader: 120 books')
    expect(sent).toEqual([])
    expect(button(dialog(), 'Bring the books').exists()).toBe(true)
    await submit()
    expect(sent).toEqual([{ path: 'history/accounts/fantlab', method: 'POST', body: { id: '77', name: 'Reader' } }])
    expect(router.currentRoute.value.fullPath).toBe('/my-history/5')
  })

  it('says when nobody has the name', async () => {
    serverWith({ history: { histories: [] } })
    const { page } = await open()
    await press(page, 'Type it: FantLab')
    await dialog().get('input').setValue('Nobody')
    await submit()
    expect(dialog().get('[role=alert]').text()).toContain('Nobody has this name.')
  })

  it('signs in to Hardcover, with the key of before when none is typed', async () => {
    const { sent, all } = serverWith({ history: { histories: [] }, 'POST history/accounts/hardcover': { histories: [6] } })
    const { page, router } = await open()
    await press(page, 'Sign in: Hardcover')
    expect(dialog().get('input').classes()).toContain('input-secret')
    await dialog().get('input').setValue('secret-key')
    all['PUT sources/hardcover'] = 500
    await submit()
    expect(dialog().get('[role=alert]').text()).toBe("That wasn't saved. Try again.")
    all['PUT sources/hardcover'] = {}
    await submit()
    expect(sent.slice(1)).toEqual([
      { path: 'sources/hardcover', method: 'PUT', body: { token: 'secret-key' } },
      { path: 'history/accounts/hardcover', method: 'POST', body: { name: 'Hardcover' } },
    ])
    expect(router.currentRoute.value.fullPath).toBe('/my-history/6')
    sent.length = 0
    await router.push('/my-history')
    await settled()
    await press(page, 'Sign in: Hardcover')
    await submit()
    expect(sent.map(({ path }) => path)).toEqual(['history/accounts/hardcover'])
  })

  it('asks what is in a table that no service makes', async () => {
    const table: HistoryTable = {
      columns: ['Book', 'Who', 'Mark', '', 'Read'],
      rows: 30,
      first: ['Dune', 'Frank Herbert', '9', '', '03/05/2025'],
      guess: { title: 0, author: null, stars: 2, outOf: 10, finished: 4, dayFirst: true, isbn: null },
      scales: { 2: [10, 100] },
      eitherOrder: [4],
    }
    const { sent, all } = serverWith({ history: { histories: [] }, 'POST history/files': { table } })
    const { router } = await open()
    const csv = new File(['a'], 'books.csv')
    await drop(csv)
    expect(dialog().text()).toContain('Which column is which?')
    expect(dialog().text()).toContain('books.csv, 30 rows')
    const field = (name: string) => {
      const label = dialog()
        .findAll('label')
        .find((one) => one.text() === name)!
      return dialog().get<HTMLSelectElement>(`[id="${label.attributes('for')}"]`)
    }
    expect(texts(dialog(), 'label')).toEqual(['Title', 'Author', 'Stars', 'Finished on', 'ISBN', 'Best mark', 'Dates are'])
    expect(texts(field('Title'), 'option')).toEqual(['Book', 'Who', 'Mark', 'Column 4', 'Read'])
    expect(dialog().text()).toContain('First: Dune')
    await field('Author').setValue('1')
    await field('Best mark').setValue('100')
    await field('Dates are').setValue('false')
    all['POST history/files'] = { histories: [8] }
    expect(button(dialog(), 'Looks right').exists()).toBe(true)
    await submit()
    expect(sent.at(-1)).toEqual({
      path: 'history/files?title=0&author=1&stars=2&outOf=100&finished=4&dayFirst=false',
      method: 'POST',
      body: { file: csv },
    })
    expect(router.currentRoute.value.fullPath).toBe('/my-history/8')
  })

  it('says in the dialog what is wrong with a table, and forgets it with the dialog', async () => {
    const guess = { title: 0, author: null, stars: null, outOf: 5, finished: null, dayFirst: true, isbn: null }
    const table: HistoryTable = { columns: ['Book'], rows: 1, first: ['Dune'], guess, scales: {}, eitherOrder: [] }
    serverWith({ history: { histories: [] }, 'POST history/files': { table } })
    const { page } = await open()
    await drop(file)
    vi.mocked(api).mockResolvedValueOnce(Response.json({ errorCode: 'empty' }, { status: 422 }))
    await submit()
    expect(dialog().get('[role=alert]').text()).toBe('There are no books in it.')
    expect(page.find('[role=alert]').exists()).toBe(false)
    await press(dialog(), 'Cancel')
    expect(body().find('[role=dialog]').exists()).toBe(false)
    expect(page.find('[role=alert]').exists()).toBe(false)
  })

  it.each(['PUT sources/hardcover', 'POST history/accounts/hardcover'])('brings no account once it is cancelled: %s', async (waitsFor) => {
    const { sent } = serverWith({ history: { histories: [] }, 'POST history/accounts/hardcover': { histories: [6] } })
    const { page, router } = await open()
    const answers = vi.mocked(api).getMockImplementation()!
    let answer = () => {}
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (`${init?.method} ${String(path).replace('/api/v1/bookduet/', '')}` === waitsFor) await new Promise<void>((done) => (answer = done))
      return answers(path, init)
    })
    await press(page, 'Sign in: Hardcover')
    await dialog().get('input').setValue('secret-key')
    await submit()
    await press(dialog(), 'Cancel')
    answer()
    await settled()
    expect(sent.at(-1)!.path).toBe(waitsFor.split(' ')[1])
    expect(router.currentRoute.value.fullPath).toBe('/my-history')
    await press(page, 'Sign in: Hardcover')
    expect(button(dialog(), 'Bring the books').attributes('disabled')).toBeUndefined()
    expect(dialog().find('[role=status]').exists()).toBe(false)
  })

  it('lists what is here already', async () => {
    serverWith({ history: { histories: [kindle, { ...kindle, id: 5, format: 'goodreads', name: '', isDone: false }] } })
    const { page } = await open()
    const rows = page.findAll('section[aria-labelledby=bookduet-here-already] li')
    expect(rows.map((row) => [...texts(row, 'p'), row.get('a').text(), row.get('a').attributes('href')])).toEqual([
      ['Kindle', 'Kindle.zip. 251 of 412 books count', 'See', '/my-history/4'],
      ['Goodreads', '251 of 412 books count', 'Go on', '/my-history/5'],
    ])
  })
})

describe('Choosing what counts', () => {
  const details: HistoryDetails = {
    ...kindle,
    buys: true,
    groups: [
      { group: 'Unopened', books: 97, counting: 0 },
      { group: 'Read', books: 186, counting: 186 },
      { group: 'Started', books: 65, counting: 60 },
      { group: 'Children', books: 0, counting: 0 },
    ],
  }
  const books: HistoryBook[] = [
    { id: 1, title: 'The Martian', author: 'Andy Weir', group: 'Read', counts: true, isFinished: true, finishedOn: '2025-12-02', minutes: 540 },
    { id: 2, title: 'The Gruffalo', author: 'Julia Donaldson', group: 'Read', counts: false, isFinished: true },
    { id: 3, title: 'Not yet', author: 'Somebody', group: 'Started', counts: true, isFinished: false, minutes: 20 },
  ]
  const answers = { 'history/4': details, 'history/4/books': { books, count: 3 } }
  const open = () => openAt('/my-history/4')
  const group = (page: VueWrapper, name: string) =>
    page.findAll('section[aria-labelledby=bookduet-groups] li').find((one) => one.get('button span').text() === name)!

  it('shows the groups, each with its box', async () => {
    serverWith(answers)
    const { page } = await open()
    expect(page.get('h1').text()).toBe('412 books from Kindle')
    const boxes = page.findAll<HTMLInputElement>('section[aria-labelledby=bookduet-groups] input')
    expect(texts(page, 'section[aria-labelledby=bookduet-groups] li')).toEqual([
      'Finished or rated186 books',
      'Started60 of 65 books count',
      'Bought, never opened97 books',
    ])
    expect(boxes.map(({ element }) => [element.checked, element.indeterminate])).toEqual([
      [true, false],
      [false, true],
      [false, false],
    ])
    expect(page.text()).toContain('Unticked books stay out of suggestions and statistics.')
  })

  it('calls those of a list of wishes what they are', async () => {
    serverWith({ ...answers, 'history/4': { ...details, format: 'goodreads', buys: false } })
    const { page } = await open()
    expect(group(page, 'Only wanted').text()).toContain('97 books')
  })

  it('shows the books with their time and day', async () => {
    serverWith(answers)
    const { page } = await open()
    expect(texts(page, 'thead th')).toEqual(['Counts', 'Cover', 'Book', 'Time', 'Finished'])
    expect(page.findAll('tbody tr').map((row) => texts(row, 'td').slice(2))).toEqual([
      ['The MartianAndy Weir', '9 h', 'December 2, 2025'],
      ['The GruffaloJulia Donaldson', '', 'No date'],
      ['Not yetSomebody', '20 min', ''],
    ])
    expect(page.findAll<HTMLInputElement>('tbody input').map(({ element }) => element.checked)).toEqual([true, false, true])
  })

  it('takes whole groups and single books, and says when it could not', async () => {
    const { sent, all } = serverWith(answers)
    const { page } = await open()
    await group(page, 'Started').get('input').trigger('change')
    await settled()
    await group(page, 'Finished or rated').get('input').trigger('change')
    await settled()
    await page.get('input[aria-label="The Gruffalo counts"]').trigger('change')
    await settled()
    expect(sent.map(({ path, body }) => [path, body])).toEqual([
      ['history/4/counts', { group: 'Started', counts: true }],
      ['history/4/counts', { group: 'Read', counts: false }],
      ['history/4/counts', { books: [2], counts: true }],
    ])
    all['PUT history/4/counts'] = 500
    await page.get('input[aria-label="The Martian counts"]').trigger('change')
    await settled()
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('keeps the place in the list, and the keyboard on the box, while it ticks', async () => {
    const { asked, all } = serverWith({
      ...answers,
      'history/4/books?order=date': { books: books.slice(0, 2), count: 3 },
      'history/4/books?order=date&skip=2': { books: books.slice(2), count: 3 },
    })
    const { page } = await open()
    await press(page, 'Show more (2 of 3)')
    const box = page.get<HTMLInputElement>('input[aria-label="Not yet counts"]')
    box.element.focus()
    box.element.click()
    expect(box.element.disabled).toBe(false)
    all['history/4'] = { ...details, counting: 250 }
    await settled()
    expect(box.element.checked).toBe(false)
    expect(document.activeElement).toBe(box.element)
    expect(page.findAll('tbody tr')).toHaveLength(3)
    expect(button(page, 'Use 250 books').exists()).toBe(true)

    const started = group(page, 'Started').get<HTMLInputElement>('input')
    started.element.focus()
    started.element.click()
    await settled()
    expect(box.element.checked).toBe(true)
    expect(document.activeElement).toBe(started.element)
    expect(asked.filter((path) => path.startsWith('history/4/books'))).toHaveLength(2)

    // One that wasn't saved goes back.
    all['PUT history/4/counts'] = 500
    const first = () => page.get<HTMLInputElement>('input[aria-label="The Martian counts"]')
    first().element.click()
    await settled()
    expect(first().element.checked).toBe(true)
    started.element.click()
    await settled()
    expect([started.element.checked, started.element.indeterminate]).toEqual([false, true])
  })

  /** The server takes its time to save, until it is let go on. */
  function slowly() {
    const answers = vi.mocked(api).getMockImplementation()!
    let goOn = () => {}
    vi.mocked(api).mockImplementation(async (path, init) => {
      if (String(path).endsWith('/counts')) await new Promise<void>((done) => (goOn = done))
      return answers(path, init)
    })
    return async () => {
      goOn()
      await settled()
    }
  }

  it('shows what was ticked in a list that came before it was saved', async () => {
    const { all } = serverWith(answers)
    const { page } = await open()
    const save = slowly()
    await group(page, 'Started').get('input').trigger('change')
    all['history/4/books'] = { books: [{ ...books[2], counts: false }], count: 1 }
    await group(page, 'Started').get('button').trigger('click')
    await settled()
    all['history/4/books'] = { books: [{ ...books[2], counts: true }], count: 1 }
    await save()
    expect(page.get<HTMLInputElement>('input[aria-label="Not yet counts"]').element.checked).toBe(true)
  })

  it('does not go on when the last tick could not be saved', async () => {
    const { sent } = serverWith({ ...answers, 'PUT history/4/counts': 500 })
    const { page, router } = await open()
    const save = slowly()
    await page.get('input[aria-label="The Gruffalo counts"]').trigger('change')
    await press(page, 'Use 251 books')
    await save()
    expect(sent.map(({ path }) => path)).toEqual(['history/4/counts'])
    expect(router.currentRoute.value.fullPath).toBe('/my-history/4')
    // Now that this was said, it is the reader's word.
    await press(page, 'Use 251 books')
    expect(router.currentRoute.value.fullPath).toBe('/my-history/4/done')
  })

  it('narrows the books to a group, a name and an order', async () => {
    const { asked } = serverWith(answers)
    const { page } = await open()
    expect(asked.at(-1)).toBe('history/4/books?order=date')
    await group(page, 'Started').get('button').trigger('click')
    await settled()
    expect(asked.at(-1)).toBe('history/4/books?group=Started&order=date')
    expect(group(page, 'Started').get('button').attributes('aria-pressed')).toBe('true')
    expect(texts(page, 'thead th')[2]).toBe('Started')
    expect(choices(page, 'Order')).toEqual(['By date', 'By title', 'By author', 'By time'])
    await pick(page, 'Order', 'time')
    await page.get('input[aria-label="Find a book or author"]').setValue('weir')
    await vi.waitFor(() => expect(asked.at(-1)).toBe('history/4/books?group=Started&text=weir&order=time'))
    await group(page, 'Started').get('button').trigger('click')
    await settled()
    expect(asked.at(-1)).toBe('history/4/books?text=weir&order=time')
  })

  it('shows more books, and says when none fits', async () => {
    const { all } = serverWith({
      ...answers,
      'history/4/books?order=date': { books: books.slice(0, 2), count: 3 },
      'history/4/books?order=date&skip=2': { books: books.slice(2), count: 3 },
    })
    const { page } = await open()
    await press(page, 'Show more (2 of 3)')
    expect(page.findAll('tbody tr')).toHaveLength(3)
    all['history/4/books'] = { books: [], count: 0 }
    await pick(page, 'Order', 'title')
    expect(page.get('[role=status]').text()).toBe('No book fits.')
  })

  it('uses them, and goes on to what became of them', async () => {
    const { sent, all } = serverWith(answers)
    const { page, router } = await openAt('/my-history/4?next=5')
    all['POST history/4/use'] = 500
    await press(page, 'Use 251 books')
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
    all['POST history/4/use'] = {}
    await press(page, 'Use 251 books')
    expect(sent.at(-1)!.path).toBe('history/4/use')
    expect(router.currentRoute.value.fullPath).toBe('/my-history/4/done?next=5')
  })

  it('says when the history is gone', async () => {
    serverWith({})
    expect((await open()).page.get('[role=alert]').text()).toBe('This history is gone.')
  })
})

describe('What became of it', () => {
  const outcome: HistoryOutcome = { ...kindle, finished: 185, hours: 251, since: 2024, found: 238, unsure: 2, unknown: 6 }
  const unsure = {
    books: [
      { id: 21, title: 'The White Guard', author: 'Bulgakov', maybe: shown('guard', 'Белая гвардия', { author: 'Михаил Булгаков', bookId: 3 }) },
      { id: 22, title: 'Life of Pi (Illustrated)', author: 'Martel, Yann', maybe: shown('pi', 'Жизнь Пи', { author: 'Янн Мартел' }) },
    ],
  }
  const answers = { 'history/4/outcome': outcome, 'history/4/unsure': unsure }
  const open = (then = '') => openAt(`/my-history/4/done${then}`)
  const row = (page: VueWrapper, title: string) => page.findAll('section li').find((one) => one.text().includes(title))!

  it('shows three numbers', async () => {
    const { all } = serverWith(answers)
    const { page } = await open()
    const numbers = (of: VueWrapper) => of.findAll('ul.grid > li').map((one) => texts(one, 'span'))
    expect(page.get('h1').text()).toBe('Your history is here')
    expect(numbers(page)).toEqual([
      ['185', 'books finished, 251 h since 2024'],
      ['238', 'found in our catalogues'],
      ['6', 'not recognised, counted by name'],
    ])
    page.unmount()
    all['history/4/outcome'] = { ...outcome, finished: 1, hours: 0 }
    expect(numbers((await open()).page)[0]).toEqual(['1', 'book finished'])
  })

  it('asks about those nobody was sure of', async () => {
    serverWith(answers)
    const { page } = await open()
    const section = page.get('section[aria-labelledby=bookduet-unsure]')
    expect(section.get('h2').text()).toMatch(/^Check 2 books\s*We weren't sure about these$/)
    expect(row(page, 'The White Guard').text()).toMatch(/The White Guard.*Bulgakov.*Белая гвардия\s*Михаил Булгаков\. Yours/s)
    expect(row(page, 'Life of Pi').text()).toMatch(/Жизнь Пи\s*Янн Мартел/)
    expect(row(page, 'Life of Pi').text()).not.toContain('Yours')
    expect(texts(row(page, 'Life of Pi'), 'button')).toEqual(['Yes', 'Another', 'Leave it'])
  })

  it('takes yes, no and another', async () => {
    const { sent, asked, all } = serverWith({ ...answers, search: { books: [shown('guard2', 'The White Guard')] } })
    const { page } = await open()
    await press(page, 'Yes, it is: The White Guard')
    await press(page, 'Leave it as it is: Life of Pi (Illustrated)')
    await press(page, 'It is another book: The White Guard')
    expect(asked.at(-1)).toBe('search?text=The+White+Guard')
    await dialog().get('input[type=radio]').setValue()
    all['PUT history/4/books/21/work'] = 500
    await submit()
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
    expect(body().find('[role=dialog]').exists()).toBe(true)
    all['PUT history/4/books/21/work'] = {}
    await submit()
    expect(body().find('[role=dialog]').exists()).toBe(false)
    expect(sent.map(({ path, body }) => [path, body])).toEqual([
      ['history/4/books/21/work', { key: 'guard' }],
      ['history/4/books/22/work', { key: null }],
      ['history/4/books/21/work', { key: 'guard2' }],
      ['history/4/books/21/work', { key: 'guard2' }],
    ])
  })

  it('has no such card when all is sure, and leads on', async () => {
    serverWith({ ...answers, 'history/4/unsure': { books: [] } })
    const { page } = await open()
    expect(page.find('section').exists()).toBe(false)
    const links = page.findAll('a').map((one) => [one.text(), one.attributes('href')])
    expect(links).toEqual([
      ['See suggestions', '/discover/for-you'],
      ['See my reading', '/my-reading'],
    ])
    const second = await open('?next=5,6')
    expect(second.page.get('a').text()).toBe('Go on with the next one')
    expect(second.page.get('a').attributes('href')).toBe('/my-history/5?next=6')
  })

  it('is undone only when that is said twice', async () => {
    const { sent, all } = serverWith(answers)
    const { page, router } = await open()
    await press(page, 'Undo this import')
    const sure = () => body().get('[role=alertdialog], [role=dialog]')
    expect(sure().text()).toContain('412 books from Kindle leave your taste and your statistics.')
    expect(sent).toEqual([])
    all['DELETE history/4'] = 500
    await press(sure(), 'Undo it')
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
    all['DELETE history/4'] = {}
    await press(sure(), 'Undo it')
    expect(sent.at(-1)).toEqual({ path: 'history/4', method: 'DELETE', body: undefined })
    expect(success).toHaveBeenCalledWith('The import is undone.')
    expect(router.currentRoute.value.fullPath).toBe('/my-history')
  })
})
