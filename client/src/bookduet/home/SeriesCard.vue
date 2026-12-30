<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import type { HomePart, NextPart } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { formatNumber } from '@/i18n/formatters'
import { pageOf } from '../discover/places'
import ScoreLine from '../discover/ScoreLine.vue'
import { useAnswer } from '../useAnswer'
import BigBook from './BigBook.vue'
import HomeCard from './HomeCard.vue'
import { nameOf } from './parts'

/** The next part of the series that the reader read last. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { answer, failed, load } = useAnswer<{ parts: NextPart[] }>(() => '/api/v1/bookduet/home/next')
const parts = computed(() => answer.value?.parts ?? [])
const at = ref(0)
const next = computed(() => parts.value[at.value % parts.value.length])
</script>

<template>
  <HomeCard v-if="!answer || next" :part="part" :title="nameOf(part)" :is-loading="!answer" :failed="failed" @again="load">
    <BigBook v-if="next" :book="next.book">
      <ScoreLine :score="next.book.score" :ratings="next.book.ratings" />
      <p class="break-words text-muted-foreground">
        {{ t('bookduet.home.after', { series: next.series, number: formatNumber(next.number), title: next.after }) }}
      </p>
      <template #buttons>
        <Button as-child>
          <RouterLink :to="pageOf(next.book)" :aria-label="`${t('bookduet.home.read')}: ${next.book.title}`">{{
            t('bookduet.home.read')
          }}</RouterLink>
        </Button>
        <Button v-if="parts.length > 1" type="button" variant="secondary" @click="at++">{{ t('bookduet.home.another') }}</Button>
      </template>
    </BigBook>
  </HomeCard>
</template>
