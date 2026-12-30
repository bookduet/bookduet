<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import type { HomePart } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { fetchHighlightOfTheDay } from '@/features/dashboard/api/dashboard-widget.api'
import { useWidgetData } from '@/features/dashboard/composables/useWidgetData'
import HomeCard from './HomeCard.vue'
import { nameOf } from './parts'

/** What the reader marked in a book, another one each day. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { data, loading, error, refresh } = useWidgetData(fetchHighlightOfTheDay)
const passages = computed(() => (data.value ? [data.value, ...(data.value.others ?? [])] : []))
const at = ref(0)
const passage = computed(() => passages.value[at.value % passages.value.length])
const page = computed(() => ({
  name: 'book-detail',
  params: { bookId: passage.value!.bookId },
  query: { tab: 'highlights', annotationId: passage.value!.annotationId },
}))
const whence = computed(() => [passage.value!.bookTitle ?? t('dashboard.common.untitled'), passage.value!.chapterTitle].filter(Boolean).join(', '))
</script>

<template>
  <HomeCard v-if="loading || error || passage" :part="part" :title="nameOf(part)" :is-loading="loading" :failed="error && !data" @again="refresh">
    <template v-if="passage">
      <blockquote class="line-clamp-6 font-serif text-lg break-words text-foreground" dir="auto" aria-live="polite">{{ passage.text }}</blockquote>
      <div class="mt-auto flex flex-wrap items-center gap-x-4 gap-y-2 pt-3 text-sm">
        <RouterLink :to="page" class="min-w-0 flex-1 break-words text-muted-foreground hover:text-foreground hover:underline">{{
          whence
        }}</RouterLink>
        <Button v-if="passages.length > 1" type="button" variant="secondary" size="sm" @click="at++">{{ t('bookduet.home.another') }}</Button>
      </div>
    </template>
  </HomeCard>
</template>
