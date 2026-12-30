<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { Compass } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'

const { t } = useI18n()
const TABS = ['for-you', 'bestsellers', 'best', 'authors', 'free'] as const
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.discover.title')" :icon="Compass" />
    <nav :aria-label="t('bookduet.discover.title')" class="flex gap-6 overflow-x-auto border-b border-border">
      <RouterLink
        v-for="tab in TABS"
        :key="tab"
        :to="{ name: `bookduet-${tab}` }"
        class="-mb-px shrink-0 border-b-2 border-transparent py-2 text-sm font-semibold text-muted-foreground hover:text-foreground focus-visible:rounded-xs focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-ring"
        active-class="border-primary! text-primary!"
      >
        {{ t(`bookduet.discover.tabs.${tab}`) }}
      </RouterLink>
    </nav>
    <RouterView v-slot="{ Component, route }">
      <component :is="Component" :key="route.name" />
    </RouterView>
  </div>
</template>
