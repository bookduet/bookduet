<script setup lang="ts">
import { computed, onScopeDispose, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { Plus, Search } from '@lucide/vue'
import type { ReadBook, ReadBookChange } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select } from '@/components/ui/select'
import { savePersonalRating } from '@/features/book/lib/personal-rating'
import { formatDate, formatNumber } from '@/i18n/formatters'
import { useWish } from '../discover/useWish'
import ListState from '../ListState.vue'
import { send } from '../useAnswer'
import ElsewhereDialog from './ElsewhereDialog.vue'
import FinishedRow from './FinishedRow.vue'
import FixDialog from './FixDialog.vue'
import SourceSelect from './SourceSelect.vue'
import { useFinished } from './useFinished'

const { t } = useI18n()
const { wish, choose } = useWish({ text: '', year: '', source: '' })
const { answer, books, months, isLoading, failed, load, isMoreLoading, isMoreFailed, loadMore } = useFinished(() => wish.value)

let waiting: ReturnType<typeof setTimeout> | undefined
onScopeDispose(() => clearTimeout(waiting))
function handleSearch(text: string | number) {
  clearTimeout(waiting)
  waiting = setTimeout(() => choose('text', text), 300)
}

const isAdding = ref(false)
const fixing = ref<ReadBook | null>(null)
const what = ref<'date' | 'match'>('date')
const isBusy = ref(false)
const isNarrowed = computed(() => Object.values(wish.value).some(Boolean))

const keyIn = ({ past, bookId, key, title, on }: ReadBook) => [past, bookId, key, title, on].join('|')
const nameOf = (at: Date | null, isThisYear: boolean) =>
  at ? formatDate(at, { month: 'long', ...(isThisYear ? {} : { year: 'numeric' }) }) : t('bookduet.reading.noDay')

async function saved(saving: Promise<boolean>): Promise<boolean> {
  isBusy.value = true
  const isDone = await saving
  if (isDone) await load()
  else toast.error(t('bookduet.discover.notSaved'))
  isBusy.value = false
  return isDone
}

const change = (past: number, body: ReadBookChange) => saved(send(`/api/v1/bookduet/reading/finished/${past}`, 'PUT', body))

function handleFix(book: ReadBook, which: 'date' | 'match') {
  what.value = which
  fixing.value = book
}

async function handleFixed(body: ReadBookChange) {
  if (await change(fixing.value!.past!, body)) fixing.value = null
}

function handleRate({ bookId, past }: ReadBook, stars: number | null) {
  if (bookId === undefined) return change(past!, { stars })
  return saved(
    savePersonalRating(bookId, stars).then(
      () => true,
      () => false,
    ),
  )
}

async function handleNotMine({ past, title }: ReadBook) {
  if (!(await change(past!, { counts: false }))) return
  toast.success(t('bookduet.reading.leftOut', { title }), {
    action: { label: t('bookduet.reading.undo'), onClick: () => void change(past!, { counts: true }) },
  })
}

function handleAdded(title: string) {
  isAdding.value = false
  toast.success(t('bookduet.reading.added', { title }))
  void load()
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <div class="relative w-56 max-w-full">
      <Search class="pointer-events-none absolute start-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
      <Input
        :model-value="wish.text"
        type="search"
        class="ps-9"
        maxlength="200"
        :aria-label="t('bookduet.reading.find')"
        :placeholder="t('bookduet.reading.find')"
        @update:model-value="handleSearch"
      />
    </div>
    <Select :model-value="wish.year" :aria-label="t('bookduet.reading.year')" class="w-auto" @update:model-value="choose('year', $event)">
      <option value="">{{ t('bookduet.reading.tabs.all') }}</option>
      <option v-for="year in answer?.years ?? (wish.year ? [wish.year] : [])" :key="year" :value="String(year)">{{ year }}</option>
    </Select>
    <SourceSelect :model-value="wish.source" :sources="answer?.sources ?? []" @update:model-value="choose('source', $event)" />
    <Button type="button" variant="secondary" class="ms-auto" @click="isAdding = true">
      <Plus class="size-4" aria-hidden="true" />{{ t('bookduet.reading.elsewhere') }}
    </Button>
  </div>
  <ListState v-if="!answer" :failed="failed" :is-loading="isLoading" @again="load" />
  <p v-else-if="answer.count === 0" role="status" class="text-muted-foreground">
    {{ t(isNarrowed ? 'bookduet.discover.none' : 'bookduet.reading.noneFinished') }}
  </p>
  <div v-else class="flex flex-col gap-4 rounded-lg border border-border bg-card px-4 py-3" :aria-busy="isLoading">
    <section v-for="{ month, at, isThisYear, count, books: its } in months" :key="month">
      <h2 class="border-b border-border py-2 text-sm text-muted-foreground">
        {{ t('bookduet.reading.inMonth', { month: nameOf(at, isThisYear), count }) }}
      </h2>
      <ul class="divide-y divide-border">
        <FinishedRow
          v-for="book in its"
          :key="keyIn(book)"
          :book="book"
          :busy="isBusy"
          @rate="handleRate(book, $event)"
          @date="handleFix(book, 'date')"
          @match="handleFix(book, 'match')"
          @not-mine="handleNotMine(book)"
        />
      </ul>
    </section>
    <p v-if="isMoreFailed" role="alert" class="text-destructive">{{ t('bookduet.discover.failed') }}</p>
    <Button v-if="books.length < answer.count" type="button" variant="outline" class="self-center" :disabled="isMoreLoading" @click="loadMore">
      {{ t('bookduet.discover.more', { shown: formatNumber(books.length), all: formatNumber(answer.count) }) }}
    </Button>
  </div>
  <ElsewhereDialog :open="isAdding" @close="isAdding = false" @added="handleAdded" />
  <FixDialog :book="fixing" :what="what" :busy="isBusy" @close="fixing = null" @change="handleFixed" />
</template>
