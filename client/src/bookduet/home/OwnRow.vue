<script setup lang="ts">
import { computed } from 'vue'
import type { HomePart, ShownBook } from '@bookorbit/types'
import { useAnswer } from '../useAnswer'
import { nameOf } from './parts'
import RowCard from './RowCard.vue'

/** What was added last, what the reader wants to read, or the unread books of their authors. */
const props = defineProps<{ part: HomePart }>()
const PATHS: Partial<Record<HomePart, string>> = { Added: 'added', Wanted: 'wanted', Authors: 'authors' }
const { answer, failed, load } = useAnswer<{ books: ShownBook[] }>(() => `/api/v1/bookduet/home/${PATHS[props.part]}`)
const books = computed(() => answer.value?.books ?? [])
</script>

<template>
  <RowCard v-if="!answer || books.length" :part="part" :title="nameOf(part)" :books="books" :is-loading="!answer" :failed="failed" @again="load" />
</template>
