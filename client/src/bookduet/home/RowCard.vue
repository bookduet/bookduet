<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import type { RouteLocationRaw } from 'vue-router'
import type { HomePart, ShownBook } from '@bookorbit/types'
import BookGrid from '../discover/BookGrid.vue'
import HomeCard from './HomeCard.vue'
import { IN_ROW } from './parts'
import RowMenu from './RowMenu.vue'

/** A row of books. "See all" goes to the page that has them, or shows the rest here when there is none. */
const props = withDefaults(
  defineProps<{
    part: HomePart
    title: string
    hint?: string
    books: ShownBook[]
    all?: RouteLocationRaw
    isLoading?: boolean
    failed?: string | boolean | null
  }>(),
  { hint: '', all: undefined },
)
const emit = defineEmits<{ again: [] }>()
const { t } = useI18n()
const showsAll = ref(false)
const some = computed(() => (showsAll.value ? props.books : props.books.slice(0, IN_ROW)))
const LINK = 'rounded-xs text-primary hover:underline focus-visible:outline-2 focus-visible:outline-ring'
</script>

<template>
  <HomeCard :part="part" :title="title" :hint="hint" wide :is-loading="isLoading" :failed="failed" @again="emit('again')">
    <template #side>
      <RouterLink v-if="all" :to="all" :class="LINK" :aria-label="`${t('bookduet.forYou.seeAll')}: ${title}`">
        {{ t('bookduet.forYou.seeAll') }}
      </RouterLink>
      <button
        v-else-if="books.length > IN_ROW"
        type="button"
        :class="LINK"
        :aria-expanded="showsAll"
        :aria-label="`${t(showsAll ? 'bookduet.forYou.fewer' : 'bookduet.forYou.seeAll')}: ${title}`"
        @click="showsAll = !showsAll"
      >
        {{ t(showsAll ? 'bookduet.forYou.fewer' : 'bookduet.forYou.seeAll') }}
      </button>
      <RowMenu :part="part" :name="title" on-home />
    </template>
    <BookGrid :books="some" />
  </HomeCard>
</template>
