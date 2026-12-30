<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { BestsellerList } from '@bookorbit/types'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'
import { pageOf, wordOf } from './places'
import ScoreLine from './ScoreLine.vue'
import ShownCover from './ShownCover.vue'

const props = defineProps<{ book: BestsellerList['books'][number]; number?: number }>()
const { t } = useI18n()
const { hidesRatings } = useWebsiteChoice()

const word = computed(() => wordOf(props.book))
const place = computed(() => t('bookduet.discover.placeInShop', { place: props.book.place }))
</script>

<template>
  <tr>
    <td class="ps-4 text-base text-muted-foreground tabular-nums">{{ number }}</td>
    <td class="py-2"><ShownCover :book="book" plain class="w-10!" /></td>
    <td class="px-3 py-2">
      <RouterLink :to="pageOf(book)" class="font-semibold break-words text-foreground hover:underline">{{ book.title }}</RouterLink>
      <span class="block break-words text-muted-foreground">{{ book.author }}</span>
      <span class="flex flex-wrap gap-x-3 text-xs sm:hidden"><ScoreLine :score="book.score" :ratings="book.ratings" /></span>
    </td>
    <td v-if="!hidesRatings" class="px-3 py-2 max-sm:hidden"><ScoreLine :score="book.score" :ratings="book.ratings" /></td>
    <td class="px-3 py-2 text-muted-foreground tabular-nums max-md:hidden">{{ place }}</td>
    <td class="pe-4 text-end">
      <RouterLink
        :to="pageOf(book)"
        :aria-label="t('bookduet.discover.stateOf', { state: t(`bookduet.discover.state.${word}`), title: book.title })"
        class="inline-block rounded-md px-2.5 py-1 text-xs font-semibold whitespace-nowrap"
        :class="word === 'get' ? 'bg-primary/15 text-primary hover:bg-primary/25' : 'border border-border text-muted-foreground hover:bg-muted'"
      >
        {{ t(`bookduet.discover.state.${word}`) }}
      </RouterLink>
    </td>
  </tr>
</template>
