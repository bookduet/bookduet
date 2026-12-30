<script setup lang="ts">
import { computed, onScopeDispose, ref, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Search } from '@lucide/vue'
import type { ShownBook } from '@bookorbit/types'
import { Input } from '@/components/ui/input'
import ShownCover from './discover/ShownCover.vue'
import { useAnswer } from './useAnswer'

/** Finds any book that the server or a site knows, and lets the reader choose one. */
type Found = Pick<ShownBook, 'key' | 'title' | 'author' | 'cover' | 'year'>
const chosen = defineModel<Found | null>({ required: true })
/** What is typed, for a book that nobody knows. */
const typed = defineModel<string>('typed', { default: '' })
const { t } = useI18n()
const name = useId()

const MOST = 12
const WAIT = 300
const asked = ref(typed.value.trim())
let waiting: ReturnType<typeof setTimeout> | undefined
onScopeDispose(() => clearTimeout(waiting))

watch(typed, (now) => now.trim() || (asked.value = ''))

const { answer, isLoading, failed } = useAnswer<{ books: Found[] }>(() =>
  asked.value ? `/api/v1/bookduet/search?${new URLSearchParams({ text: asked.value })}` : null,
)
const books = computed(() => (answer.value?.books ?? []).slice(0, MOST))

function handleType(text: string | number) {
  typed.value = String(text)
  chosen.value = null
  clearTimeout(waiting)
  waiting = setTimeout(() => (asked.value = typed.value.trim()), WAIT)
}
</script>

<template>
  <div class="relative">
    <Search class="pointer-events-none absolute start-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
    <Input
      :model-value="typed"
      type="search"
      class="ps-9"
      autocomplete="off"
      maxlength="200"
      :aria-label="t('bookduet.find.label')"
      :placeholder="t('bookduet.find.label')"
      @update:model-value="handleType"
      @keydown.enter.prevent
    />
  </div>
  <ul v-if="books.length" class="max-h-72 min-h-24 space-y-1 overflow-y-auto p-0.5" :aria-busy="isLoading">
    <li v-for="book in books" :key="book.key">
      <label
        class="flex cursor-pointer items-center gap-3 rounded-md border border-transparent p-1.5 hover:bg-muted has-checked:border-primary/40 has-checked:bg-primary/10 has-focus-visible:outline-2 has-focus-visible:outline-ring"
      >
        <input type="radio" class="sr-only" :name="name" :value="book.key" :checked="chosen?.key === book.key" @change="chosen = book" />
        <ShownCover :book="book" plain class="w-8! shrink-0" />
        <span class="min-w-0 text-sm">
          <span class="block font-semibold break-words text-foreground">{{ book.title }}</span>
          <span class="block break-words text-muted-foreground">{{ [book.author, book.year].filter(Boolean).join(', ') }}</span>
        </span>
      </label>
    </li>
  </ul>
  <p v-if="failed" role="alert" class="text-sm text-destructive">{{ t('bookduet.discover.failed') }}</p>
  <p v-else role="status" class="text-sm text-muted-foreground empty:hidden">
    {{ isLoading ? t('bookduet.discover.loading') : answer && !books.length ? t('bookduet.find.nothing') : '' }}
  </p>
</template>
