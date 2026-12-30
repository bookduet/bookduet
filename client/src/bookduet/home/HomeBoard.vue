<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useEventListener } from '@vueuse/core'
import { useDashboardWidgets } from '@/features/dashboard/composables/useDashboardWidgets'
import { provideWidgetMemory } from '@/features/dashboard/composables/useWidgetData'
import ListState from '../ListState.vue'
import { CARDS } from './cards'
import { useHome } from './useHome'
import { provideSuggestions } from './useSuggestions'

/** The parts of Home in the reader's order. A part without anything to say isn't there. */
const { t } = useI18n()
const { home, parts, ask, refresh } = useHome()
const { libraryIds, saveLibraryScope } = useDashboardWidgets()
const failed = ref(false)
const isReady = ref(false)
provideSuggestions()
provideWidgetMemory()

async function load() {
  failed.value = false
  const isThere = !!home.value
  // BookOrbit's dashboard could be kept to some libraries. Nothing here shows that or could change it.
  if (libraryIds.value) await saveLibraryScope(null).catch(() => {})
  failed.value = !(await ask())
  isReady.value = !failed.value
  if (isThere) await refresh()
}
onMounted(load)
useEventListener(window, 'focus', refresh)
</script>

<template>
  <ListState v-if="!home || !isReady" :failed="failed" :is-loading="!failed" @again="load" />
  <p v-else-if="!parts.length" class="py-16 text-center text-muted-foreground">{{ t('bookduet.home.empty') }}</p>
  <div v-else class="flex flex-wrap items-stretch gap-3.5">
    <component :is="CARDS[part]" v-for="part in parts" :key="part" :part="part" />
    <p class="hidden w-full py-16 text-center text-muted-foreground only:block">{{ t('bookduet.home.nothing') }}</p>
  </div>
</template>
