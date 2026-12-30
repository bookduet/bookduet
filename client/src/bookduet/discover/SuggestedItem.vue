<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { SuggestedBook } from '@bookorbit/types'
import { pageOf } from './places'
import { reasonOf } from './reasons'
import ScoreLine from './ScoreLine.vue'
import ShownCover from './ShownCover.vue'

/** A suggestion with its reason. The reader's own can be opened, others can be got. */
const props = defineProps<{ book: SuggestedBook; busy: boolean }>()
const emit = defineEmits<{ refuse: [] }>()
const { t } = useI18n()
const word = computed(() => (props.book.bookId ? 'bookduet.forYou.read' : 'bookduet.discover.state.get'))
const reason = computed(() => reasonOf(props.book))
</script>

<template>
  <li class="flex items-center gap-4 border-b border-border py-3 text-sm">
    <ShownCover :book="book" class="w-14! shrink-0 self-start" />
    <div class="min-w-0 flex-1">
      <RouterLink :to="pageOf(book)" class="block font-semibold break-words text-foreground hover:underline">{{ book.title }}</RouterLink>
      <span class="block break-words text-muted-foreground">{{ book.author }}</span>
      <span class="block text-xs"><ScoreLine :score="book.score" :ratings="book.ratings" /></span>
      <span v-if="reason" class="mt-0.5 block break-words text-primary">{{ reason }}</span>
    </div>
    <div class="flex w-20 shrink-0 flex-col items-center gap-2 text-center">
      <RouterLink
        :to="pageOf(book)"
        :aria-label="t('bookduet.discover.stateOf', { state: t(word), title: book.title })"
        class="rounded-md px-3 py-1.5 text-xs font-semibold"
        :class="book.bookId ? 'bg-primary text-primary-foreground hover:bg-primary/90' : 'bg-primary/15 text-primary hover:bg-primary/25'"
      >
        {{ t(word) }}
      </RouterLink>
      <button
        type="button"
        class="text-xs text-muted-foreground hover:text-foreground hover:underline focus-visible:outline-2 focus-visible:outline-ring"
        :disabled="busy"
        :aria-label="t('bookduet.discover.stateOf', { state: t('bookduet.discover.mark.Never'), title: book.title })"
        @click="emit('refuse')"
      >
        {{ t('bookduet.discover.mark.Never') }}
      </button>
    </div>
  </li>
</template>
