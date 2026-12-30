<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { ChartNoAxesColumn } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import PageTabs from '../PageTabs.vue'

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
    <PageTabs
      :label="t('bookduet.reading.title')"
      :tabs="TABS"
      prefix="bookduet-reading-"
      :name="(tab) => (tab === 'year' ? year : t(`bookduet.reading.tabs.${tab}`))"
    />
    <RouterView v-slot="{ Component, route }">
      <component :is="Component" :key="route.name" />
    </RouterView>
  </div>
</template>
