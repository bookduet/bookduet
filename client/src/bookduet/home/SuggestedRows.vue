<script setup lang="ts">
import { computed } from 'vue'
import type { HomePart } from '@bookorbit/types'
import { namesOf } from '../discover/reasons'
import { nameOf, PART_OF } from './parts'
import RowCard from './RowCard.vue'
import { useSuggestions } from './useSuggestions'

/** The suggestions of one kind, which may be several rows. */
const props = defineProps<{ part: HomePart }>()
const { answer, failed, load } = useSuggestions(false)
const rows = computed(() => (answer.value?.rows ?? []).filter(({ kind }) => PART_OF[kind] === props.part).map((row) => ({ ...row, ...namesOf(row) })))
const ALL = { name: 'bookduet-for-you' }
</script>

<template>
  <RowCard v-if="!answer" :part="part" :title="nameOf(part)" :books="[]" is-loading :failed="failed" @again="load" />
  <RowCard
    v-for="row in rows"
    :key="row.id"
    :part="part"
    :title="part === 'Audio' ? nameOf(part) : row.title"
    :hint="row.hint"
    :books="row.books"
    :all="ALL"
  />
</template>
