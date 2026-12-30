<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { Ban, BookOpen, Check, Plus } from '@lucide/vue'
import type { BookMark, BookPage, Why } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { formatList } from '@/i18n/formatters'
import { send, useAnswer } from '../useAnswer'
import BookGrid from './BookGrid.vue'
import OffersCard from './OffersCard.vue'
import { pageOf } from './places'
import RatingsCard from './RatingsCard.vue'
import { reasonOf } from './reasons'
import ScoreLine from './ScoreLine.vue'
import ShownCover from './ShownCover.vue'

/** A book that the library may not have. The library's own keep their page. */
const props = defineProps<{ bookKey: string }>()
const { t, locale } = useI18n()
const path = computed(() => `/api/v1/bookduet/website/books/${encodeURIComponent(props.bookKey)}`)
const { answer: page, failed, load } = useAnswer<BookPage>(() => path.value)
// It comes later, and only says more.
const { answer: why } = useAnswer<Why>(
  () => `/api/v1/bookduet/taste/why/${encodeURIComponent(props.bookKey)}?${new URLSearchParams({ language: locale.value.slice(0, 2) })}`,
)
const reason = computed(() => page.value && why.value && reasonOf({ author: page.value.book.author, ...why.value }))

const MARKS = [
  { mark: 'Want', icon: Plus },
  { mark: 'Read', icon: Check },
  { mark: 'Never', icon: Ban },
] as const
const mark = ref<BookMark | null>(null)
const isBusy = ref(false)
watch(page, (now) => (mark.value = now?.book.mark ?? null), { immediate: true })

const about = computed(() => {
  if (!page.value) return ''
  const { book, pages } = page.value
  const minutes = book.minutes
  const long =
    minutes && (minutes < 60 ? t('bookduet.discover.minutes', { count: minutes }) : t('bookduet.discover.hours', { count: Math.round(minutes / 60) }))
  return [book.year, pages && t('bookduet.discover.pages', { count: pages }), long].filter(Boolean).join(' · ')
})
const series = computed(() => {
  const { series: name, number } = page.value?.book ?? {}
  return name && (number ? t('bookduet.discover.inSeries', { name, number }) : name)
})

async function handleMark(chosen: BookMark) {
  const next = mark.value === chosen ? null : chosen
  isBusy.value = true
  const isDone = await send(`${path.value}/mark`, 'PUT', { mark: next })
  isBusy.value = false
  if (isDone) mark.value = next
  else toast.error(t('bookduet.discover.notSaved'))
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="page?.book.title ?? ''" :icon="BookOpen" />
    <p v-if="failed" role="alert" class="text-destructive">
      {{ t(failed === 'missing' ? 'bookduet.discover.noBook' : 'bookduet.discover.failed') }}
      <button v-if="failed === 'broken'" type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
    </p>
    <p v-else-if="!page" role="status" class="text-muted-foreground">{{ t('bookduet.discover.askingSites') }}</p>
    <template v-else>
      <div class="grid items-start gap-4 lg:grid-cols-[1fr_20rem]">
        <section class="flex gap-5 rounded-lg border border-border bg-card p-4 max-sm:flex-col" :aria-label="page.book.title">
          <ShownCover :book="page.book" class="w-36! shrink-0 self-start" />
          <div class="flex min-w-0 flex-col gap-2">
            <RouterLink
              v-if="page.book.author"
              :to="{ name: 'bookduet-author', params: { name: page.book.author } }"
              class="self-start text-lg font-semibold text-foreground hover:underline"
            >
              {{ page.book.author }}
            </RouterLink>
            <p v-if="series" class="text-sm text-muted-foreground">{{ series }}</p>
            <p v-if="about" class="text-sm text-muted-foreground">{{ about }}</p>
            <p class="text-sm"><ScoreLine :score="page.book.score" :ratings="page.book.ratings" long /></p>
            <p v-if="reason" class="text-sm text-primary">{{ reason }}</p>
            <p v-if="page.genres.length" class="text-sm text-muted-foreground">{{ formatList(page.genres.map(({ name }) => name)) }}</p>
            <p v-if="page.text" class="text-sm break-words whitespace-pre-line text-foreground">{{ page.text }}</p>
            <RouterLink
              v-if="page.book.bookId"
              :to="pageOf(page.book)"
              class="self-start rounded-md bg-primary px-4 py-2 text-sm font-semibold text-primary-foreground hover:bg-primary/90"
            >
              {{ t('bookduet.discover.toLibrary') }}
            </RouterLink>
            <div v-else role="group" :aria-label="t('bookduet.discover.yours')" class="mt-1 flex flex-wrap gap-2">
              <Button
                v-for="each in MARKS"
                :key="each.mark"
                type="button"
                size="sm"
                :variant="mark === each.mark ? 'default' : 'secondary'"
                :aria-pressed="mark === each.mark"
                :disabled="isBusy"
                @click="handleMark(each.mark)"
              >
                <component :is="each.icon" class="size-4" aria-hidden="true" />
                {{ t(`bookduet.discover.mark.${each.mark}`) }}
              </Button>
            </div>
          </div>
        </section>
        <RatingsCard :ratings="page.ratings" />
      </div>
      <OffersCard :book-key="bookKey" />
      <section v-if="page.alike.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-alike">
        <h2 id="bookduet-alike" class="mb-3 font-semibold text-foreground">{{ t('bookduet.discover.alike') }}</h2>
        <BookGrid :books="page.alike" />
      </section>
    </template>
  </div>
</template>
