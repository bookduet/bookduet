<script setup lang="ts">
defineProps<{ number: string; about: string }>()
</script>

<template>
  <li class="rounded-lg border border-border bg-card p-4">
    <span class="block text-xl font-bold text-foreground tabular-nums">{{ number }}</span>
    <span class="block text-sm text-muted-foreground">{{ about }}</span>
  </li>
</template>
