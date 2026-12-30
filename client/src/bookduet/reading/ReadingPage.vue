<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { ChartNoAxesColumn } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'

const { t } = useI18n()
const TABS = ['week', 'month', 'year', 'all', 'finished'] as const
const year = String(new Date().getFullYear())
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.reading.title')" :icon="ChartNoAxesColumn">
      <!-- What a tab puts there itself. -->
      <template #actions><div id="bookduet-reading-actions" class="empty:hidden" /></template>
    </PageTitleRow>
    <nav :aria-label="t('bookduet.reading.title')" class="flex gap-6 overflow-x-auto border-b border-border">
      <RouterLink
        v-for="tab in TABS"
        :key="tab"
        :to="{ name: `bookduet-reading-${tab}` }"
        class="-mb-px shrink-0 border-b-2 border-transparent py-2 text-sm font-semibold text-muted-foreground hover:text-foreground focus-visible:rounded-xs focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-ring"
        active-class="border-primary! text-primary!"
      >
        {{ tab === 'year' ? year : t(`bookduet.reading.tabs.${tab}`) }}
      </RouterLink>
    </nav>
    <RouterView v-slot="{ Component, route }">
      <component :is="Component" :key="route.name" />
    </RouterView>
  </div>
</template>
