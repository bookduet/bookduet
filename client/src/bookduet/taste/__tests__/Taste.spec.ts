import { enableAutoUnmount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { MyTaste } from '@bookorbit/types'
import { api } from '@/lib/api'
import { button, inEnglish, openAt, press, serverWith, settled, texts } from '../../__tests__/world'

const { error, success, user } = vi.hoisted(() => ({
  error: vi.fn<(message: string) => void>(),
  success: vi.fn<(message: string) => void>(),
  user: { id: 4000 },
}))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('vue-sonner', () => ({ toast: { error, success } }))

enableAutoUnmount(afterEach)
beforeEach(async () => {
  vi.clearAllMocks()
  user.id++
  await inEnglish()
})

const genres = [
  { id: 'fantasy', name: 'Fantasy' },
  { id: 'poetry', name: 'Poetry' },
]
const taste: MyTaste = {
  words: 'Умная проза с юмором',
  likes: [
    { kind: 'Genre', name: 'fantasy' },
    { kind: 'Author', name: 'Roger Zelazny' },
  ],
  never: [{ kind: 'Theme', name: 'zombies' }],
  popular: 3,
  histories: [{ id: 4, format: 'kindle', name: '', at: 0, isDone: true, isFromPhone: false, books: 412, counting: 251 }],
  keptOut: 161,
}

describe('My taste', () => {
  const answers = { 'genres/en': genres, taste }
  const open = () => openAt('/my-taste')
  const group = (page: VueWrapper, title: string) => page.findAll('[role=group]').find((one) => one.get('h3').text() === title)!
  const names = (page: VueWrapper, title: string) => texts(group(page, title), 'li').slice(0, -1)

  it('shows what the reader likes and never wants', async () => {
    serverWith(answers)
    const { page } = await open()
    expect(page.get('h1').text()).toBe('My taste')
    expect(names(page, 'You like')).toEqual(['Fantasy', 'Roger Zelazny'])
    expect(names(page, 'Never show')).toEqual(['zombies'])
    expect(texts(page, '[role=group] button')).toEqual(['Add', 'Add'])
  })

  it('takes things out once Change is pressed', async () => {
    const { sent } = serverWith(answers)
    const { page } = await open()
    await press(page, 'Change')
    await press(page, 'Take out Fantasy')
    await press(page, 'Take out zombies')
    expect(sent.map(({ path, method, body }) => [path, method, body])).toEqual([
      ['taste', 'PUT', { likes: [taste.likes[1]] }],
      ['taste', 'PUT', { never: [] }],
    ])
    await press(page, 'Done')
    expect(texts(page, '[role=group] button')).toEqual(['Add', 'Add'])
  })

  it('leaves everything within reach while the words are saved', async () => {
    const { sent } = serverWith(answers)
    const { page } = await open()
    await press(page, 'Add to "You like"')
    const words = page.get('textarea')
    await words.setValue('Something short')
    void words.trigger('blur')
    expect(sent.map(({ body }) => body)).toEqual([{ words: 'Something short' }])
    await page.vm.$nextTick()
    await press(group(page, 'You like'), 'Poetry')
    expect(sent.at(-1)!.body).toEqual({ likes: [...taste.likes, { kind: 'Genre', name: 'poetry' }] })
  })

  it('takes genres, authors and themes', async () => {
    const { sent } = serverWith(answers)
    const { page } = await open()
    await press(page, 'Add to "You like"')
    const likes = group(page, 'You like')
    expect(texts(likes, '[aria-label=Genre] button')).toEqual(['Poetry'])
    await press(likes, 'Poetry')
    expect(button(likes, 'Add author').attributes('disabled')).toBeDefined()
    await likes.get('input').setValue(' Виктор Пелевин ')
    await likes.get('form').trigger('submit')
    await settled()
    await likes.get('input').setValue('first contact')
    await press(likes, 'Add theme')
    await likes.get('input').setValue('ROGER zelazny')
    await press(likes, 'Add author')
    await likes.get('form').trigger('submit')
    await settled()
    expect(sent.map(({ body }) => (body as Pick<MyTaste, 'likes'>).likes.at(-1))).toEqual([
      { kind: 'Genre', name: 'poetry' },
      { kind: 'Author', name: 'Виктор Пелевин' },
      { kind: 'Theme', name: 'first contact' },
    ])
  })

  it('keeps the words when one is done writing, and only when they changed', async () => {
    const { sent, all } = serverWith(answers)
    const { page } = await open()
    const words = page.get<HTMLTextAreaElement>('textarea')
    expect(words.element.value).toBe('Умная проза с юмором')
    await words.trigger('blur')
    expect(sent).toEqual([])
    await words.setValue('No horror. ')
    all.taste = { ...taste, words: 'No horror.' }
    await words.trigger('blur')
    await settled()
    expect(sent).toEqual([{ path: 'taste', method: 'PUT', body: { words: 'No horror.' } }])
    expect(page.get('[role=status]').text()).toBe('Saved.')
  })

  it('asks how much popular books are preferred', async () => {
    const { sent, all } = serverWith(answers)
    const { page } = await open()
    const popular = page.get<HTMLSelectElement>('select')
    expect(page.get(`label[for="${popular.attributes('id')}"]`).text()).toBe('Prefer popular books')
    expect(texts(popular, 'option')).toEqual(['No', 'A little', 'Yes', 'A lot'])
    expect(popular.element.value).toBe('3')
    await popular.setValue('1')
    await settled()
    expect(sent.at(-1)!.body).toEqual({ popular: 1 })
    all['PUT taste'] = 500
    await popular.setValue('2')
    await settled()
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('says what shapes it besides, and leads there', async () => {
    const { all } = serverWith(answers)
    const { page } = await open()
    expect(page.text()).toContain('412 books from Kindle, 251 of them shape your suggestions.')
    expect(page.text()).toContain('161 books kept out.')
    const links = (of: VueWrapper) => of.findAll('a').map((one) => [one.text(), one.attributes('href')])
    expect(links(page)).toEqual([
      ['Bring more', '/my-history'],
      ['See them', '/my-taste/not-mine'],
    ])
    page.unmount()
    all.taste = { ...taste, histories: [], likes: [], never: [] }
    const empty = (await open()).page
    expect(empty.text()).toContain('Nothing was brought yet.')
    expect(links(empty)[0]).toEqual(['Bring my history', '/my-history'])
    expect(() => button(empty, 'Change')).toThrow('There is no "Change"')
  })
})

describe('Not my taste', () => {
  const books = [
    { title: 'The Gruffalo', author: 'Julia Donaldson', past: 12 },
    { title: 'A dull one', author: 'Somebody', key: 'dull' },
  ]
  const open = () => openAt('/my-taste/not-mine')

  it('lists what is kept out, each with a way back', async () => {
    const { sent, all } = serverWith({ 'taste/kept-out': { books, count: 2 } })
    const { page } = await open()
    expect(page.get('h1').text()).toBe('Not my taste')
    expect(page.get('[role=status]').text()).toBe('2 books')
    expect(texts(page, 'li')).toEqual([
      expect.stringMatching(/The Gruffalo.*Julia Donaldson.*Bring back/) as string,
      expect.stringMatching(/A dull one.*Somebody.*Bring back/) as string,
    ])
    await press(page, 'Bring back The Gruffalo')
    await press(page, 'Bring back A dull one')
    expect(sent.map(({ path, body }) => [path, body])).toEqual([
      ['taste/kept-out/back', { past: 12 }],
      ['taste/kept-out/back', { key: 'dull' }],
    ])
    expect(success).toHaveBeenLastCalledWith('A dull one counts again.')
    all['POST taste/kept-out/back'] = 500
    await press(page, 'Bring back A dull one')
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
  })

  it('finds them and shows more', async () => {
    const { asked, all } = serverWith({
      'taste/kept-out': { books: books.slice(0, 1), count: 2 },
      'taste/kept-out?&skip=1': { books: books.slice(1), count: 2 },
    })
    const { page } = await open()
    await press(page, 'Show more (1 of 2)')
    expect(page.findAll('li')).toHaveLength(2)
    all['taste/kept-out'] = { books: [], count: 0 }
    await page.get('input[aria-label="Find a book or author"]').setValue('dull')
    await vi.waitFor(() => expect(asked.at(-1)).toBe('taste/kept-out?text=dull'))
    await settled()
    expect(page.get('[role=status]').text()).toBe('No book fits.')
    page.unmount()
    expect((await open()).page.get('[role=status]').text()).toBe('No book is kept out.')
  })
})
