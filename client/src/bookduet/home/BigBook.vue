<script setup lang="ts">
import type { ShownBook } from '@bookorbit/types'
import { pageOf } from '../discover/places'
import ShownCover from '../discover/ShownCover.vue'

/** One book with its cover, what is to say of it, and what can be done. */
defineProps<{ book: Pick<ShownBook, 'key' | 'title' | 'cover' | 'bookId'> }>()
defineSlots<{ default(): unknown; buttons(): unknown }>()
</script>

<template>
  <div class="flex gap-4">
    <RouterLink :to="pageOf(book)" class="w-22 shrink-0 rounded focus-visible:outline-2 focus-visible:outline-ring" tabindex="-1" aria-hidden="true">
      <ShownCover :key="book.key" :book="book" />
    </RouterLink>
    <div class="flex min-w-0 flex-1 flex-col gap-1.5 text-sm">
      <RouterLink :to="pageOf(book)" class="text-base font-semibold break-words text-foreground hover:underline">{{ book.title }}</RouterLink>
      <slot />
      <div class="mt-1.5 flex flex-wrap gap-2"><slot name="buttons" /></div>
    </div>
  </div>
</template>
