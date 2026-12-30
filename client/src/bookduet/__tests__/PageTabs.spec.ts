import { enableAutoUnmount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { api } from '@/lib/api'
import { inEnglish, openAt, serverWith, settled } from './world'

vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))

const shownInView: string[] = []

beforeEach(async () => {
  await inEnglish()
  shownInView.length = 0
  vi.spyOn(Element.prototype, 'scrollIntoView').mockImplementation(function (this: Element) {
    shownInView.push(this.textContent?.trim() ?? '')
  })
})
afterEach(() => vi.restoreAllMocks())
enableAutoUnmount(afterEach)

it('brings the open tab into view, where a phone has no room for all', async () => {
  serverWith({ 'reading/finished': { books: [], count: 0, years: [], sources: [] } })
  const { router } = await openAt('/my-reading/finished')
  expect(shownInView).toEqual(['Finished books'])

  await router.push('/my-reading/week')
  await settled()
  expect(shownInView).toEqual(['Finished books', 'This week'])
})
