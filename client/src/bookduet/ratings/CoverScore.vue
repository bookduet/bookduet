<script setup lang="ts">
import { onMounted } from 'vue'
import ScoreLine from '../discover/ScoreLine.vue'
import { useLibraryScore } from './useLibraryScore'
import { useWebsiteChoice } from './useWebsiteChoice'

/** Under the cover of a book of the library. */
const props = defineProps<{ bookId: number }>()
const { showsRatings, ask } = useWebsiteChoice()
const score = useLibraryScore(() => props.bookId, showsRatings)

onMounted(ask)
</script>

<template>
  <div v-if="showsRatings" class="h-4 w-full truncate text-[0.675rem]/4" data-testid="bookduet-cover-score">
    <ScoreLine v-if="score !== undefined" :score="score?.score" :ratings="score?.ratings" />
  </div>
</template>
