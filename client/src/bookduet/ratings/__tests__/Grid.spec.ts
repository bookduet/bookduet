import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { computed } from 'vue'
import type { BookCard } from '@bookorbit/types'
import { useDisplaySettings } from '@/composables/useDisplaySettings'
import VirtualBookGrid from '@/features/book/components/VirtualBookGrid.vue'
import { api } from '@/lib/api'
import { serverWith } from '../../discover/__tests__/world'

const { user } = vi.hoisted(() => ({ user: { id: 500 } }))
vi.mock('@/lib/api', async (original) => ({ ...(await original<object>()), api: vi.fn<typeof api>() }))
vi.mock('@/features/auth/composables/useAuth', () => ({ useAuth: () => ({ user: computed(() => user) }) }))
vi.mock('vue-virtual-scroller', () => ({
  RecycleScroller: { props: ['items'], template: '<div><slot v-for="item in items" :item="item" /></div>' },
}))
vi.mock('@/features/book/components/BookCoverCard.vue', async () => {
  const CoverScore = (await import('../CoverScore.vue')).default
  return {
    default: {
      components: { CoverScore },
      props: ['book', 'showLabel', 'showScore'],
      template: '<CoverScore v-if="showScore" :book-id="book.id" />',
    },
  }
})

const { cardInfoMode, gridCardPrimaryLabel, gridCardSecondaryLabel } = useDisplaySettings()

describe('A grid of books with scores', () => {
  beforeEach(() => void user.id++)
  afterEach(() => {
    cardInfoMode.value = 'below-cover'
    gridCardSecondaryLabel.value = 'hidden'
  })

  const open = async (showsRatings = true) => {
    serverWith({ choice: { showsRatings }, scores: [] })
    const page = mount(VirtualBookGrid, { props: { books: [{ id: 1 } as BookCard], coverSize: 120, gridGap: 12 } })
    await flushPromises()
    return { hasScore: page.find('[data-testid=bookduet-cover-score]').exists(), room: /--book-grid-label-height: (\d+)px/.exec(page.html())?.[1] }
  }

  it('has the title under the cover, until a reader chooses otherwise', () => {
    expect([cardInfoMode.value, gridCardPrimaryLabel.value]).toEqual(['below-cover', 'book-title'])
  })

  it('has room for the score under what else is there', async () => {
    expect(await open()).toEqual({ hasScore: true, room: '40' })
    gridCardSecondaryLabel.value = 'author'
    expect(await open()).toEqual({ hasScore: true, room: '56' })
    cardInfoMode.value = 'hover-overlay'
    expect(await open()).toEqual({ hasScore: true, room: '16' })
  })

  it('has none for a reader who wants bare covers or no ratings', async () => {
    expect(await open(false)).toEqual({ hasScore: false, room: '24' })
    cardInfoMode.value = 'off'
    expect(await open()).toEqual({ hasScore: false, room: '0' })
  })
})
