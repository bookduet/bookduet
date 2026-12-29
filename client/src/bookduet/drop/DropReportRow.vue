<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { BookCheck, BookPlus, CircleAlert, CircleHelp, Copy, Lock } from '@lucide/vue'
import type { DropReport } from '@bookorbit/types'
import { formatRelativeTimeFromNow } from '@/i18n/formatters'

const props = defineProps<{ report: DropReport }>()

const { t } = useI18n()

const ICONS = { joined: BookCheck, own: BookPlus, asked: CircleHelp, there: Copy, locked: Lock, broken: CircleAlert, failed: CircleAlert }
const icon = computed(() => ICONS[props.report.how])
const isWrong = computed(() => ['locked', 'broken', 'failed'].includes(props.report.how))
const says = computed(() => {
  const { how, why } = props.report
  return [t(`bookduet.drop.how.${how}`), why && t(`bookduet.drop.why.${why}`)].filter(Boolean).join(' ')
})
const when = computed(() => formatRelativeTimeFromNow(props.report.at, { smallestUnit: 'minute' }))
</script>

<template>
  <li class="flex gap-3 py-3" data-testid="drop-report">
    <component :is="icon" :size="18" class="mt-0.5 shrink-0" :class="isWrong ? 'text-destructive' : 'text-primary'" aria-hidden="true" />
    <div class="min-w-0 flex-1">
      <p class="break-words">
        <RouterLink
          v-if="report.bookId"
          :to="{ name: 'book-detail', params: { bookId: report.bookId } }"
          class="font-medium text-foreground hover:underline"
        >
          {{ report.title }}
        </RouterLink>
        <span v-else class="font-medium text-foreground">{{ report.title }}</span>
        <span v-if="report.author" class="text-muted-foreground"> · {{ report.author }}</span>
      </p>
      <p class="text-sm break-words text-muted-foreground">{{ says }}</p>
    </div>
    <time :datetime="report.at" class="shrink-0 text-sm text-muted-foreground">{{ when }}</time>
  </li>
</template>
