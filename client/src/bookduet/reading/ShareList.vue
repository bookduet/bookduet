<script setup lang="ts">
import { computed } from 'vue'

/** Names with a bar each, the longest one first. */
const props = defineProps<{ rows: { name: string; many: number; amount: string }[] }>()
const most = computed(() => Math.max(1, ...props.rows.map(({ many }) => many)))
</script>

<template>
  <ul class="flex flex-col gap-3 text-sm">
    <li v-for="row in rows" :key="row.name" class="flex items-center gap-3">
      <span class="max-w-1/2 truncate font-semibold text-foreground" :title="row.name">{{ row.name }}</span>
      <span class="h-1 min-w-8 flex-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
        <span class="block h-full rounded-full bg-primary" :style="{ width: `${(row.many / most) * 100}%` }" />
      </span>
      <span class="font-semibold whitespace-nowrap text-foreground tabular-nums">{{ row.amount }}</span>
    </li>
  </ul>
</template>
