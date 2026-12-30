<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { SlidersHorizontal } from '@lucide/vue'
import type { ForYou, SuggestedBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import ListState from '../ListState.vue'
import { PART_OF } from '../home/parts'
import RowMenu from '../home/RowMenu.vue'
import { send, useAnswer } from '../useAnswer'
import BookGrid from './BookGrid.vue'
import { namesOf } from './reasons'
import SuggestedItem from './SuggestedItem.vue'
import { useWish } from './useWish'

/** Suggestions with their reasons, then rows of the genres the reader likes. */
const { t, locale } = useI18n()
const { wish, choose } = useWish({ mine: 'false' })
const { answer, isLoading, failed, load } = useAnswer<ForYou>(() => {
  const said = { language: locale.value.slice(0, 2), mine: wish.value.mine === 'true' ? 'true' : '' }
  return `/api/v1/bookduet/taste/for-you?${new URLSearchParams(Object.entries(said).filter(([, value]) => value))}`
})

const FIRST = 6
const showsAll = ref<ReadonlySet<string>>(new Set())
const refused = ref<ReadonlySet<string>>(new Set())
const isBusy = ref(false)

const rows = computed(() =>
  (answer.value?.rows ?? []).flatMap((row) => {
    const books = row.books.filter(({ key }) => !refused.value.has(key))
    const isAll = showsAll.value.has(row.id)
    return books.length ? [{ ...row, ...namesOf(row), isAll, count: books.length, books: isAll ? books : books.slice(0, FIRST) }] : []
  }),
)
const picks = computed(() => rows.value.find(({ kind }) => kind === 'Pick'))
const others = computed(() => rows.value.filter(({ kind }) => kind !== 'Pick'))

function handleAll(id: string) {
  const now = new Set(showsAll.value)
  if (!now.delete(id)) now.add(id)
  showsAll.value = now
}

async function mark({ key }: SuggestedBook, isRefused: boolean): Promise<boolean> {
  isBusy.value = true
  const isDone = await send(`/api/v1/bookduet/website/books/${encodeURIComponent(key)}/mark`, 'PUT', { mark: isRefused ? 'Never' : null })
  isBusy.value = false
  if (!isDone) toast.error(t('bookduet.discover.notSaved'))
  else refused.value = new Set(isRefused ? [...refused.value, key] : [...refused.value].filter((each) => each !== key))
  return isDone
}

async function handleRefuse(book: SuggestedBook) {
  if (!(await mark(book, true))) return
  toast.success(t('bookduet.forYou.refused', { title: book.title }), {
    action: { label: t('bookduet.reading.undo'), onClick: () => void mark(book, false) },
  })
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <div role="group" :aria-label="t('bookduet.discover.whose')" class="flex gap-2">
      <button
        v-for="mine in ['true', 'false']"
        :key="mine"
        type="button"
        :aria-pressed="wish.mine === mine"
        class="rounded-full border px-3 py-1 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
        :class="wish.mine === mine ? 'border-primary/40 bg-primary/15 font-semibold text-primary' : 'border-border text-foreground hover:bg-muted'"
        @click="choose('mine', mine)"
      >
        {{ t(mine === 'true' ? 'bookduet.discover.myLibrary' : 'bookduet.discover.everything') }}
      </button>
    </div>
    <Button as-child variant="secondary" class="ms-auto">
      <RouterLink :to="{ name: 'bookduet-taste' }"><SlidersHorizontal class="size-4" aria-hidden="true" />{{ t('bookduet.taste.title') }}</RouterLink>
    </Button>
  </div>
  <ListState v-if="!answer" :failed="failed" :is-loading="isLoading" @again="load" />
  <p v-else-if="!rows.length" role="status" class="text-muted-foreground">{{ t('bookduet.forYou.nothing') }}</p>
  <div v-else class="flex flex-col gap-4" :aria-busy="isLoading">
    <section v-if="picks" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-picks">
      <h2 id="bookduet-picks" class="font-semibold text-foreground">
        {{ t('bookduet.forYou.rows.Pick') }}
        <span class="ms-2 text-sm font-normal text-muted-foreground">
          {{ answer.from ? t('bookduet.forYou.from', { count: answer.from }) : t('bookduet.forYou.fromNobody') }}
        </span>
      </h2>
      <ul class="grid gap-x-7 md:grid-cols-2">
        <SuggestedItem v-for="book in picks.books" :key="book.key" :book="book" :busy="isBusy" @refuse="handleRefuse(book)" />
      </ul>
      <Button v-if="picks.count > FIRST" type="button" variant="ghost" size="sm" class="mt-2 text-primary" @click="handleAll(picks.id)">
        {{ t(picks.isAll ? 'bookduet.forYou.fewer' : 'bookduet.forYou.seeAll') }}
      </Button>
    </section>
    <section v-for="row in others" :key="row.id" class="rounded-lg border border-border bg-card p-4" :aria-label="row.title">
      <div class="mb-3 flex flex-wrap items-baseline gap-x-2">
        <h2 class="font-semibold text-foreground">{{ row.title }}</h2>
        <span v-if="row.hint" class="text-sm text-muted-foreground">{{ row.hint }}</span>
        <button
          v-if="row.count > FIRST"
          type="button"
          class="ms-auto text-sm text-primary hover:underline focus-visible:outline-2 focus-visible:outline-ring"
          :aria-expanded="row.isAll"
          :aria-label="`${t(row.isAll ? 'bookduet.forYou.fewer' : 'bookduet.forYou.seeAll')}: ${row.title}`"
          @click="handleAll(row.id)"
        >
          {{ t(row.isAll ? 'bookduet.forYou.fewer' : 'bookduet.forYou.seeAll') }}
        </button>
        <div v-if="PART_OF[row.kind]" class="self-center" :class="{ 'ms-auto': row.count <= FIRST }">
          <RowMenu :part="PART_OF[row.kind]!" :name="row.title" />
        </div>
      </div>
      <BookGrid :books="row.books" />
    </section>
  </div>
</template>
