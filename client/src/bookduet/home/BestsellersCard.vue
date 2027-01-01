<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { Bestsellers, HomePart } from '@bookorbit/types'
import { formatRelativeFromNow } from '@/i18n/formatters'
import { byScore } from '../discover/bestsellers'
import { useCountry } from '../discover/country'
import { isRead } from '../discover/places'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'
import { useAnswer } from '../useAnswer'
import { listOf, nameOf } from './parts'
import RowCard from './RowCard.vue'
import { useHome } from './useHome'

/** The list that the reader chose, or the first one of their country, without what they read or refused. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { home } = useHome()
const { country: here } = useCountry()
const { hidesRatings } = useWebsiteChoice()
const country = computed(() => home.value?.list?.country ?? here.value)
const { answer, failed, load } = useAnswer<Bestsellers>(() =>
  country.value ? `/api/v1/bookduet/website/bestsellers?country=${country.value}` : null,
)
const list = computed(() => listOf(answer.value, home.value?.list?.id))
const books = computed(() => {
  const left = (list.value?.books ?? []).filter((book) => !isRead(book) && book.mark !== 'Never')
  const { rated, unrated } = byScore(left, hidesRatings.value)
  return [...rated, ...unrated]
})
const hint = computed(() =>
  list.value ? t('bookduet.home.updated', { list: list.value.name, when: formatRelativeFromNow(list.value.updatedAt) }) : '',
)
const all = computed(() => ({
  name: 'bookduet-bestsellers',
  query: { country: country.value, list: list.value?.id, audio: String(!!list.value?.audio) },
}))
</script>

<template>
  <RowCard
    v-if="!answer || books.length"
    :part="part"
    :title="nameOf(part)"
    :hint="hint"
    :books="books"
    :all="all"
    :is-loading="!answer"
    :failed="failed"
    @again="load"
  />
</template>
