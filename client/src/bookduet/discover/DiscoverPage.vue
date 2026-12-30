<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { Compass } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import PageTabs from '../PageTabs.vue'

const { t } = useI18n()
const TABS = ['for-you', 'bestsellers', 'best', 'authors', 'free'] as const
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.discover.title')" :icon="Compass" />
    <PageTabs :label="t('bookduet.discover.title')" :tabs="TABS" prefix="bookduet-" :name="(tab) => t(`bookduet.discover.tabs.${tab}`)" />
    <RouterView v-slot="{ Component, route }">
      <component :is="Component" :key="route.name" />
    </RouterView>
  </div>
</template>
