<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Settings } from '@lucide/vue'
import SidebarBadge from '@/components/sidebar/SidebarBadge.vue'
import SidebarNavItem from '@/components/sidebar/SidebarNavItem.vue'
import SidebarZone from '@/components/sidebar/SidebarZone.vue'
import type { SidebarNavZone } from '@/composables/useSidebarNav'
import { formatCompactNumber } from '@/i18n/formatters'

/** What is for keeping the library, folded until it is needed, and the settings, which stay in view however long the rest is. */
const props = defineProps<{ manage: SidebarNavZone | null; isRail: boolean }>()
const emit = defineEmits<{ navigate: [] }>()
const { t } = useI18n()
/** Work that waits on the user shows on the folded group too. */
const waiting = computed(() => (props.manage?.entries ?? []).reduce((sum, { badge }) => sum + (badge?.tone === 'accent' ? badge.value : 0), 0))
</script>

<template>
  <div class="flex max-h-1/2 shrink-0 flex-col border-t border-sidebar-border">
    <SidebarZone
      v-if="manage"
      class="min-h-0 overflow-y-auto pb-0 group-data-[collapsible=icon]:[scrollbar-width:none]"
      :label="t('bookduet.sidebar.manage')"
      :section-id="manage.sectionId ?? undefined"
      :always-open="isRail"
      :count="waiting"
    >
      <SidebarNavItem
        v-for="entry in manage.entries"
        :key="entry.id"
        :is-active="entry.isActive"
        :tooltip="entry.badge?.label ?? entry.label"
        :signal="entry.signal"
        :to="entry.to"
        :icon="entry.icon"
        :label="entry.label"
        :data-tour="entry.tourId"
        @navigate="emit('navigate')"
      >
        <template #badge>
          <SidebarBadge v-if="entry.badge" :tone="entry.badge.tone" :label="entry.badge.label">{{
            formatCompactNumber(entry.badge.value)
          }}</SidebarBadge>
        </template>
      </SidebarNavItem>
    </SidebarZone>
    <SidebarZone :label="null" class="shrink-0">
      <SidebarNavItem
        :is-active="false"
        :tooltip="t('components.appHeader.settings')"
        :to="{ name: 'settings-libraries' }"
        :icon="Settings"
        :label="t('components.appHeader.settings')"
        @navigate="emit('navigate')"
      />
    </SidebarZone>
  </div>
</template>
