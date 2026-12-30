<script setup lang="ts" generic="Tab extends string">
import { nextTick, useTemplateRef, watch } from 'vue'
import { useRoute } from 'vue-router'

/** The tabs of a page, each with a page of its own under `prefix` and its name. */
defineProps<{ label: string; tabs: readonly Tab[]; prefix: string; name: (tab: Tab) => string }>()

const route = useRoute()
const bar = useTemplateRef('bar')
// A phone has no room for all of them, and the open one may be the last.
watch(
  () => route.name,
  async () => {
    await nextTick()
    bar.value?.querySelector('[aria-current="page"]')?.scrollIntoView({ block: 'nearest', inline: 'center' })
  },
  { immediate: true, flush: 'post' },
)
</script>

<template>
  <nav ref="bar" :aria-label="label" class="flex gap-6 overflow-x-auto border-b border-border">
    <RouterLink
      v-for="tab in tabs"
      :key="tab"
      :to="{ name: prefix + tab }"
      class="-mb-px shrink-0 border-b-2 border-transparent py-2 text-sm font-semibold text-muted-foreground hover:text-foreground focus-visible:rounded-xs focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-ring"
      active-class="border-primary! text-primary!"
    >
      {{ name(tab) }}
    </RouterLink>
  </nav>
</template>
