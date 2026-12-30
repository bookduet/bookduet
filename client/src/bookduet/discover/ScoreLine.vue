<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { Star } from '@lucide/vue'
import { formatCompactNumber, formatNumber } from '@/i18n/formatters'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'

const props = defineProps<{ score?: number | null; ratings?: number | null; long?: boolean }>()
const { t } = useI18n()
const { hidesRatings, ask } = useWebsiteChoice()
onMounted(ask)

const score = computed(() => (props.score ? formatNumber(props.score, { minimumFractionDigits: 1, maximumFractionDigits: 1 }) : ''))
const said = computed(() => t('bookduet.discover.score', { score: score.value, count: props.ratings ?? 0 }))
const many = computed(() => {
  const count = props.ratings ?? 0
  return [formatCompactNumber(count), props.long && t('bookduet.discover.ofRatings', { count })].filter(Boolean).join(' ')
})
</script>

<template>
  <template v-if="hidesRatings" />
  <span v-else-if="score" class="inline-flex min-w-0 items-center gap-1 whitespace-nowrap tabular-nums">
    <Star class="size-3 shrink-0 fill-amber-500 text-amber-500" aria-hidden="true" />
    <span class="sr-only">{{ said }}</span>
    <span class="font-semibold text-foreground" aria-hidden="true">{{ score }}</span>
    <span class="truncate text-muted-foreground" aria-hidden="true">{{ many }}</span>
  </span>
  <span v-else class="text-muted-foreground">{{ t('bookduet.discover.unrated') }}</span>
</template>
