<script setup lang="ts">
import { computed, onScopeDispose, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { Ban, Search } from '@lucide/vue'
import type { KeptOutBook, KeptOutBooks } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { formatNumber } from '@/i18n/formatters'
import { api } from '@/lib/api'
import ShownCover from '../discover/ShownCover.vue'
import { useWish } from '../discover/useWish'
import ListState from '../ListState.vue'
import { send, useAnswer } from '../useAnswer'

/** The books that shape no suggestion, each with a way back. */
const { t } = useI18n()
const { wish, choose } = useWish({ text: '' })
const path = computed(() => `/api/v1/bookduet/taste/kept-out?${new URLSearchParams(wish.value.text ? wish.value : {})}`)
const { answer, isLoading, failed, load } = useAnswer<KeptOutBooks>(() => path.value)
const more = shallowRef<{ of: KeptOutBooks | null; books: KeptOutBook[] }>({ of: null, books: [] })
const books = computed(() => [...(answer.value?.books ?? []), ...(more.value.of === answer.value ? more.value.books : [])])
const isBusy = ref(false)
const keyIn = ({ past, key }: KeptOutBook) => (past === undefined ? key : `past${past}`)

let waiting: ReturnType<typeof setTimeout> | undefined
onScopeDispose(() => clearTimeout(waiting))
function handleSearch(text: string | number) {
  clearTimeout(waiting)
  waiting = setTimeout(() => choose('text', text), 300)
}

async function handleMore() {
  const of = answer.value
  isBusy.value = true
  const response = await api(`${path.value}&skip=${books.value.length}`).catch(() => null)
  const next = response?.ok ? ((await response.json().catch(() => null)) as KeptOutBooks | null) : null
  isBusy.value = false
  if (of !== answer.value) return
  if (!next) return void toast.error(t('bookduet.discover.failed'))
  more.value = { of, books: [...(more.value.of === of ? more.value.books : []), ...next.books] }
}

async function handleBack({ key, past, title }: KeptOutBook) {
  isBusy.value = true
  const isDone = await send('/api/v1/bookduet/taste/kept-out/back', 'POST', past === undefined ? { key } : { past })
  if (isDone) {
    await load()
    toast.success(t('bookduet.taste.isBack', { title }))
  } else toast.error(t('bookduet.discover.notSaved'))
  isBusy.value = false
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-4xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.taste.notMine')" :icon="Ban" />
    <p class="text-muted-foreground">{{ t('bookduet.taste.notMineIntro') }}</p>
    <div class="relative w-64 max-w-full">
      <Search class="pointer-events-none absolute start-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
      <Input
        :model-value="wish.text"
        type="search"
        class="ps-9"
        maxlength="200"
        :aria-label="t('bookduet.find.inList')"
        :placeholder="t('bookduet.find.inList')"
        @update:model-value="handleSearch"
      />
    </div>
    <ListState v-if="!answer" :failed="failed" :is-loading="isLoading" @again="load" />
    <p v-else-if="answer.count === 0" role="status" class="text-muted-foreground">
      {{ t(wish.text ? 'bookduet.discover.none' : 'bookduet.taste.noneOut') }}
    </p>
    <template v-else>
      <p role="status" class="text-sm text-muted-foreground">{{ t('bookduet.discover.bookCount', { count: answer.count }) }}</p>
      <ul class="divide-y divide-border rounded-lg border border-border bg-card px-4 text-sm" :aria-busy="isLoading">
        <li v-for="book in books" :key="keyIn(book)" class="flex items-center gap-4 py-2">
          <ShownCover :book="book" plain class="w-9! shrink-0" />
          <div class="min-w-0 flex-1">
            <span class="block font-semibold break-words text-foreground">{{ book.title }}</span>
            <span class="block break-words text-muted-foreground">{{ book.author }}</span>
          </div>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            :disabled="isBusy"
            :aria-label="t('bookduet.taste.bringBackOne', { title: book.title })"
            @click="handleBack(book)"
          >
            {{ t('bookduet.taste.bringBack') }}
          </Button>
        </li>
      </ul>
      <Button v-if="books.length < answer.count" type="button" variant="outline" class="self-center" :disabled="isBusy" @click="handleMore">
        {{ t('bookduet.discover.more', { shown: formatNumber(books.length), all: formatNumber(answer.count) }) }}
      </Button>
    </template>
  </div>
</template>
