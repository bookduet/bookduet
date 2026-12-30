import { enableAutoUnmount, type VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { ForYou } from '@bookorbit/types'
import { api } from '@/lib/api'
import { button, inEnglish, openAt, press, serverWith, shown, texts } from '../../__tests__/world'

type Said = (message: string, options?: { action: { label: string; onClick: () => void } }) => void
const { error, success, user } = vi.hoisted(() => ({ error: vi.fn<Said>(), success: vi.fn<Said>(), user: { id: 1000 } }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('vue-sonner', () => ({ toast: { error, success } }))

enableAutoUnmount(afterEach)
beforeEach(async () => {
  vi.clearAllMocks()
  user.id++
  await inEnglish()
})

const picks = [
  {
    ...shown('guard', 'Белая гвардия', { score: 4.3, ratings: 48_000, bookId: 4, state: 'Yours' }),
    because: ['The author by another name'],
    likedByAuthor: 2,
  },
  { ...shown('mary', 'Project Hail Mary', { score: 4.5, ratings: 980_000 }), themes: ['science fiction', 'humour'] },
  { ...shown('chaos', 'The Courts of Chaos'), because: ['Nine Princes in Amber', 'Dune'], themes: ['fantasy'] },
  shown('hobbit', 'The Hobbit'),
]
const many = (name: string) => Array.from({ length: 8 }, (_, at) => shown(`${name}${at}`, `${name} ${at + 1}`))
const forYou: ForYou = {
  from: 251,
  rows: [
    { id: 'loved', kind: 'LovedInGenres', about: 'science fiction and fantasy', books: many('Loved') },
    { id: 'pick', kind: 'Pick', books: picks },
    { id: 'short', kind: 'Short', books: [shown('prince', 'The Little Prince')] },
  ],
}
const suggested = (page: VueWrapper) => page.get('section[aria-labelledby=bookduet-picks]')
const row = (page: VueWrapper, name: string) => page.get(`section[aria-label="${name}"]`)

describe('For you', () => {
  it('is the first tab, and the one that opens', async () => {
    const { asked } = serverWith({ 'taste/for-you': forYou })
    const { page, router } = await openAt('/discover')
    expect(router.currentRoute.value.name).toBe('bookduet-for-you')
    expect(texts(page, 'nav a')).toEqual(['For you', 'Bestsellers', 'Best rated', 'Authors', 'Free books'])
    expect(page.get('nav a[aria-current="page"]').text()).toBe('For you')
    expect(asked).toContain('taste/for-you?language=en')
    const taste = page.findAll('a').find((one) => one.text() === 'My taste')!
    expect(taste.attributes('href')).toBe('/my-taste')
  })

  it('suggests books with the reason for each', async () => {
    serverWith({ 'taste/for-you': forYou })
    const { page } = await openAt('/discover')
    expect(texts(suggested(page), 'h2')).toEqual(['Suggested for you From 251 books you read and rated'])
    const items = suggested(page).findAll('li')
    expect(items.map((item) => item.find('.text-primary.block').exists() && item.get('.text-primary.block').text())).toEqual([
      'You liked 2 books by Author of Белая гвардия',
      'You like science fiction and humour',
      'Because you liked Nine Princes in Amber and Dune',
      false,
    ])
    expect(items[1]!.text()).toMatch(/Project Hail Mary.*Author of Project Hail Mary.*4\.5.*980K/s)
    const [own, other] = items.map((item) => item.findAll('a').at(-1)!)
    expect([own!.text(), own!.attributes('href'), own!.attributes('aria-label')]).toEqual(['Read', '/book/4', 'Read: Белая гвардия'])
    expect([other!.text(), other!.attributes('href')]).toEqual(['Get', '/discover/book/mary'])
  })

  it('takes "Not for me" at once, and takes it back', async () => {
    const { sent, all } = serverWith({ 'taste/for-you': forYou })
    const { page } = await openAt('/discover')
    expect(texts(suggested(page), 'li button')).toEqual(Array(4).fill('Not for me'))
    await press(page, 'Not for me: Project Hail Mary')
    expect(sent).toEqual([{ path: 'books/mary/mark', method: 'PUT', body: { mark: 'Never' } }])
    expect(suggested(page).text()).not.toContain('Project Hail Mary')
    expect(success).toHaveBeenCalledWith("Project Hail Mary won't be suggested again.", expect.anything())

    const { action } = success.mock.calls[0]![1]!
    expect(action.label).toBe('Undo')
    action.onClick()
    await vi.waitFor(() => expect(suggested(page).text()).toContain('Project Hail Mary'))
    expect(sent.at(-1)!.body).toEqual({ mark: null })

    all['PUT books/hobbit/mark'] = 500
    await press(page, 'Not for me: The Hobbit')
    expect(error).toHaveBeenCalledWith("That wasn't saved. Try again.")
    expect(suggested(page).text()).toContain('The Hobbit')
  })

  it('has rows, each with the first six books until all are wanted', async () => {
    serverWith({ 'taste/for-you': forYou })
    const { page } = await openAt('/discover')
    const loved = row(page, 'Loved in science fiction and fantasy')
    expect(loved.text()).toContain('The genres you finish most')
    expect(loved.findAll('li')).toHaveLength(6)
    await press(loved, 'See all')
    expect(loved.findAll('li')).toHaveLength(8)
    await press(loved, 'Fewer')
    expect(loved.findAll('li')).toHaveLength(6)

    const short = row(page, 'Short, for one evening')
    expect(texts(short, 'li')).toEqual([expect.stringContaining('The Little Prince') as string])
    expect(() => button(short, 'See all')).toThrow('There is no "See all"')
  })

  it('keeps to the library when asked', async () => {
    const { asked } = serverWith({ 'taste/for-you': forYou })
    const { page } = await openAt('/discover')
    const pressed = () => texts(page, '[aria-label="Whose books"] [aria-pressed=true]')
    expect(pressed()).toEqual(['Everything'])
    await press(page, 'My library')
    expect(pressed()).toEqual(['My library'])
    expect(asked.at(-1)).toBe('taste/for-you?language=en&mine=true')
  })

  it('says where suggestions come from before anything was read, and when there are none', async () => {
    const { all } = serverWith({ 'taste/for-you': { ...forYou, from: 0 } })
    const first = await openAt('/discover')
    expect(suggested(first.page).text()).toContain('From what readers rate highest, until you have read something.')
    first.page.unmount()
    all['taste/for-you'] = { from: 0, rows: [] }
    const { page } = await openAt('/discover')
    expect(page.get('[role=status]').text()).toContain('Nothing to suggest yet.')
  })

  it('says when there is no answer, and asks again', async () => {
    const { all } = serverWith({ 'taste/for-you': 500 })
    const { page } = await openAt('/discover')
    expect(page.get('[role=alert]').text()).toContain('The server has no answer right now.')
    all['taste/for-you'] = forYou
    await press(page, 'Try again')
    expect(suggested(page).findAll('li')).toHaveLength(4)
  })
})
