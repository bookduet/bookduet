<script setup lang="ts">
import { computed, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { BookOpen, Headphones } from '@lucide/vue'
import { type CurrentlyReadingBook, type HomePart, isAudioFormat, type LastOpen } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { fetchCurrentlyReading } from '@/features/dashboard/api/dashboard-widget.api'
import { useWidgetData } from '@/features/dashboard/composables/useWidgetData'
import { bookLocation, readLocation } from '@/features/dashboard/lib/book-links'
import { formatPercent, formatRelativeFromNow } from '@/i18n/formatters'
import { longTimeOf } from '../times'
import { useAnswer } from '../useAnswer'
import BigBook from './BigBook.vue'
import HomeCard from './HomeCard.vue'
import { nameOf } from './parts'

/** The book that was open last, here or on a phone. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { data, error, refresh } = useWidgetData(fetchCurrentlyReading)
const { answer } = useAnswer<{ books: LastOpen[] }>(() => '/api/v1/bookduet/home/last-open')
const reasonId = useId()
const MOST_OTHERS = 3

const open = computed(() => new Map(answer.value?.books.map((book) => [book.bookId, book])))
const books = computed(() => [...(data.value?.books ?? [])].sort((a, b) => (open.value.get(b.bookId)?.at ?? 0) - (open.value.get(a.bookId)?.at ?? 0)))
const book = computed(() => books.value[0])
const others = computed(() => books.value.slice(1, 1 + MOST_OTHERS))
const titleOf = ({ title }: CurrentlyReadingBook) => title ?? t('dashboard.common.untitled')

const text = computed(() => {
  const { bookId, readFileId, readFileFormat, fileId, fileFormat } = book.value!
  if (readFileId !== null) return { bookId, fileId: readFileId, fileFormat: readFileFormat }
  return fileFormat !== null && !isAudioFormat(fileFormat) ? { bookId, fileId, fileFormat } : null
})
const sound = computed(() => {
  const { bookId, audioFileId, audioFileFormat } = book.value!
  return audioFileId ? { bookId, fileId: audioFileId, fileFormat: audioFileFormat ?? null } : null
})
const said = computed(() => {
  const { progress, secondsLeft, bookId } = book.value!
  const left = secondsLeft ? `, ${t('bookduet.home.left', { time: longTimeOf(secondsLeft / 60) })}` : ''
  const last = open.value.get(bookId)
  const when = last ? t(last.onPhone ? 'bookduet.home.onPhone' : 'bookduet.home.lastOpen', { ago: formatRelativeFromNow(last.at) }) : ''
  return `${formatPercent(Math.round(progress) / 100)}${left}. ${when}`.trim()
})
</script>

<template>
  <HomeCard v-if="!data || book" :part="part" :title="nameOf(part)" :is-loading="!data" :failed="error && !data" @again="refresh">
    <template v-if="book">
      <BigBook :book="{ key: String(book.bookId), bookId: book.bookId, title: titleOf(book) }">
        <p class="break-words text-muted-foreground">{{ book.authors.join(', ') }}</p>
        <span class="mt-1 block h-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
          <span class="block h-full rounded-full bg-primary" :style="{ width: `${Math.min(100, book.progress)}%` }" />
        </span>
        <p class="text-muted-foreground">{{ said }}</p>
        <template #buttons>
          <Button v-if="text" as-child>
            <RouterLink :to="readLocation(text)"><BookOpen class="size-4" aria-hidden="true" />{{ t('bookduet.home.read') }}</RouterLink>
          </Button>
          <Button v-if="sound" as-child :variant="text ? 'secondary' : 'default'">
            <RouterLink :to="readLocation(sound)"><Headphones class="size-4" aria-hidden="true" />{{ t('bookduet.home.listen') }}</RouterLink>
          </Button>
          <Button v-else type="button" variant="secondary" disabled :aria-describedby="reasonId">
            <Headphones class="size-4" aria-hidden="true" />{{ t('bookduet.home.listen') }}
          </Button>
          <p v-if="!sound" :id="reasonId" class="w-full text-xs text-muted-foreground">{{ t('bookduet.home.noRecording') }}</p>
        </template>
      </BigBook>
      <p v-if="others.length" class="mt-3 text-sm text-muted-foreground">
        {{ t('bookduet.home.alsoOpen') }}
        <template v-for="(each, at) in others" :key="each.bookId">
          <template v-if="at">, </template>
          <RouterLink :to="bookLocation(each.bookId)" class="text-foreground hover:underline">{{ titleOf(each) }}</RouterLink>
        </template>
      </p>
    </template>
  </HomeCard>
</template>
