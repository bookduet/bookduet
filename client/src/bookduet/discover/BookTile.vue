<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { ShownBook } from '@bookorbit/types'
import { pageOf, wordOf } from './places'
import ScoreLine from './ScoreLine.vue'
import ShownCover from './ShownCover.vue'

defineProps<{ book: ShownBook }>()
const { t } = useI18n()
</script>

<template>
  <li class="min-w-0">
    <RouterLink :to="pageOf(book)" class="group block rounded focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-ring">
      <ShownCover :book="book" class="transition-opacity group-hover:opacity-85" />
      <span class="mt-2 block truncate text-sm font-semibold text-foreground" :title="book.title">{{ book.title }}</span>
      <span class="sr-only">{{ book.author }}</span>
      <span class="block text-xs"><ScoreLine :score="book.score" :ratings="book.ratings" /></span>
      <span class="block text-xs" :class="wordOf(book) === 'get' ? 'text-primary' : 'text-muted-foreground'">
        {{ t(`bookduet.discover.state.${wordOf(book)}`) }}
      </span>
    </RouterLink>
  </li>
</template>
