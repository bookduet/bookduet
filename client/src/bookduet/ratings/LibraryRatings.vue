<script setup lang="ts">
import { onMounted } from 'vue'
import type { BookRatings } from '@bookorbit/types'
import RatingsCard from '../discover/RatingsCard.vue'
import { useAnswer } from '../useAnswer'
import { useWebsiteChoice } from './useWebsiteChoice'

/** On the page of a book of the library. */
const props = defineProps<{ bookId: number }>()
const { showsRatings, ask } = useWebsiteChoice()
const { answer } = useAnswer<{ ratings: BookRatings | null }>(() => (showsRatings.value ? `/api/v1/bookduet/website/ratings/${props.bookId}` : null))

onMounted(ask)
</script>

<template>
  <RatingsCard v-if="answer" :ratings="answer.ratings" />
</template>
