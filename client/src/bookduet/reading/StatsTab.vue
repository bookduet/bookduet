<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Star } from '@lucide/vue'
import type { MyRatedBook, MyReading, ReadingSpan } from '@bookorbit/types'
import { formatNumber } from '@/i18n/formatters'
import { pageOf } from '../discover/places'
import ShownCover from '../discover/ShownCover.vue'
import { useGenres } from '../discover/useGenres'
import { useWish } from '../discover/useWish'
import ListState from '../ListState.vue'
import { timeOf, zoneHere } from '../times'
import { useAnswer } from '../useAnswer'
import NumberCard from './NumberCard.vue'
import ReadingBars from './ReadingBars.vue'
import ShareList from './ShareList.vue'
import SourceSelect from './SourceSelect.vue'

const props = defineProps<{ span: ReadingSpan }>()
const { t } = useI18n()
const { genres } = useGenres()
const { wish, choose } = useWish({ source: '' })
const { answer, isLoading, failed, load } = useAnswer<MyReading>(() => {
  const { source } = wish.value
  return `/api/v1/bookduet/reading/stats?${new URLSearchParams({ span: props.span, zone: zoneHere(), ...(source && { source }) })}`
})

const isNothing = computed(() => answer.value?.finished === 0 && answer.value.readMinutes + answer.value.heardMinutes === 0)
const numbers = computed(() => {
  if (!answer.value) return []
  const { finished, goal, readMinutes, heardMinutes, streak, pagesAnHour } = answer.value
  const left = goal ? goal - finished : 0
  const goalSays = goal ? (left > 0 ? t('bookduet.reading.toGo', { count: left }) : t('bookduet.reading.goalMet')) : ''
  return [
    { id: 'books', number: formatNumber(finished), about: [t('bookduet.reading.books', { count: finished }), goalSays].filter(Boolean).join(', ') },
    {
      ...{ id: 'time', number: timeOf(readMinutes + heardMinutes) },
      about: t('bookduet.reading.readAndHeard', { read: timeOf(readMinutes), heard: timeOf(heardMinutes) }),
    },
    { id: 'streak', number: t('bookduet.reading.days', { count: streak.now }), about: t('bookduet.reading.inARow', { best: streak.best }) },
    ...(pagesAnHour ? [{ id: 'pace', number: formatNumber(pagesAnHour), about: t('bookduet.reading.pagesAnHour', { count: pagesAnHour }) }] : []),
  ]
})
const genreRows = computed(() =>
  (answer.value?.genres ?? []).map(({ name, minutes }) => ({
    name: name ? (genres.value.find(({ id }) => id === name)?.name ?? name) : t('bookduet.reading.other'),
    ...{ many: minutes, amount: timeOf(minutes) },
  })),
)
const authorRows = computed(() =>
  (answer.value?.authors ?? []).map(({ name, books, minutes }) =>
    books ? { name, many: books, amount: t('bookduet.discover.bookCount', { count: books }) } : { name, many: 0, amount: timeOf(minutes) },
  ),
)
const keyIn = ({ key, bookId, title }: MyRatedBook) => key ?? bookId ?? title
const linkOf = ({ key, bookId }: MyRatedBook) => (key || bookId ? pageOf({ key: key ?? '', bookId }) : null)
</script>

<template>
  <div v-if="answer" class="flex flex-col gap-4" :aria-busy="isLoading">
    <Teleport v-if="answer.sources.length > 1 || wish.source" defer to="#bookduet-reading-actions">
      <SourceSelect :model-value="wish.source" :sources="answer.sources" @update:model-value="choose('source', $event)" />
    </Teleport>
    <p v-if="isNothing" role="status" class="text-muted-foreground">
      {{ t(answer.sources.length ? 'bookduet.reading.noneThen' : 'bookduet.reading.none') }}
      <RouterLink v-if="!answer.sources.length" :to="{ name: 'bookduet-bring' }" class="text-primary underline">{{
        t('bookduet.history.title')
      }}</RouterLink>
    </p>
    <template v-else>
      <ul class="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <NumberCard v-for="each in numbers" :key="each.id" :number="each.number" :about="each.about" />
      </ul>
      <div class="grid gap-4 lg:grid-cols-[1.35fr_1fr]">
        <ReadingBars :bars="answer.bars" :span="span" />
        <section v-if="genreRows.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-genres">
          <h2 id="bookduet-genres" class="mb-4 font-semibold text-foreground">{{ t('bookduet.reading.whatYouRead') }}</h2>
          <ShareList :rows="genreRows" />
        </section>
      </div>
      <div class="grid gap-4 lg:grid-cols-2">
        <section v-if="authorRows.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-most-read">
          <h2 id="bookduet-most-read" class="mb-4 font-semibold text-foreground">{{ t('bookduet.reading.mostRead') }}</h2>
          <ShareList :rows="authorRows" />
        </section>
        <section v-if="answer.best.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-best-rated">
          <h2 id="bookduet-best-rated" class="mb-4 font-semibold text-foreground">{{ t('bookduet.reading.bestRated') }}</h2>
          <ul class="grid grid-cols-4 gap-3 text-xs">
            <li v-for="book in answer.best" :key="keyIn(book)" class="min-w-0">
              <component :is="linkOf(book) ? 'RouterLink' : 'span'" v-bind="linkOf(book) ? { to: linkOf(book) } : {}" class="block">
                <ShownCover :book="book" />
                <span class="mt-1.5 block truncate font-semibold text-foreground" :title="book.title">{{ book.title }}</span>
              </component>
              <span class="inline-flex items-center gap-1 text-muted-foreground">
                <Star class="size-3 fill-amber-500 text-amber-500" aria-hidden="true" />
                <span class="font-semibold text-foreground">{{ formatNumber(book.stars) }}</span> {{ t('bookduet.reading.you') }}
              </span>
            </li>
          </ul>
        </section>
      </div>
    </template>
  </div>
  <ListState v-else :failed="failed" :is-loading="isLoading" @again="load" />
</template>
