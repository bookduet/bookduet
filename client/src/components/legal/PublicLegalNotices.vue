<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { POWERED_BY, ORIGINAL_PROJECT_URL } from '@/bookduet/brand/notices'
import { useLegalNotices } from './useLegalNotices'

const { t } = useI18n()
const { openLegalNotices } = useLegalNotices()
</script>

<template>
  <div class="relative z-10 flex items-center justify-center gap-1.5 text-[11px] text-foreground">
    <a
      :href="ORIGINAL_PROJECT_URL"
      target="_blank"
      rel="noopener noreferrer"
      class="rounded-sm outline-hidden underline-offset-4 hover:underline focus-visible:ring-2 focus-visible:ring-ring"
    >
      {{ POWERED_BY }}
    </a>
    <span aria-hidden="true">·</span>
    <button
      type="button"
      class="rounded-sm outline-hidden underline-offset-4 hover:underline focus-visible:ring-2 focus-visible:ring-ring"
      @click="openLegalNotices"
    >
      {{ t('components.legalNotices.trigger') }}
    </button>
  </div>
</template>
