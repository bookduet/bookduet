<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import type { HomePart } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { pageOf } from '../discover/places'
import { reasonOf } from '../discover/reasons'
import ScoreLine from '../discover/ScoreLine.vue'
import BigBook from './BigBook.vue'
import HomeCard from './HomeCard.vue'
import { nameOf } from './parts'
import { useSuggestions } from './useSuggestions'

/** One of the reader's own books to read now, with the reason. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { answer, failed, load } = useSuggestions(true)
const books = computed(() => answer.value?.rows.find(({ kind }) => kind === 'Pick')?.books ?? [])
const at = ref(0)
const book = computed(() => books.value[at.value % books.value.length])
const reason = computed(() => (book.value ? reasonOf(book.value) : ''))
</script>

<template>
  <HomeCard v-if="!answer || book" :part="part" :title="nameOf(part)" :is-loading="!answer" :failed="failed" @again="load">
    <BigBook v-if="book" :book="book">
      <ScoreLine :score="book.score" :ratings="book.ratings" />
      <p class="break-words text-muted-foreground">{{ reason || book.author }}</p>
      <template #buttons>
        <Button as-child>
          <RouterLink :to="pageOf(book)" :aria-label="`${t('bookduet.home.read')}: ${book.title}`">{{ t('bookduet.home.read') }}</RouterLink>
        </Button>
        <Button v-if="books.length > 1" type="button" variant="secondary" @click="at++">{{ t('bookduet.home.another') }}</Button>
      </template>
    </BigBook>
  </HomeCard>
</template>
