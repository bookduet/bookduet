<script setup lang="ts">
withDefaults(defineProps<{ size?: number }>(), { size: 24 })
</script>

<template>
  <img src="/pwa-64x64.png" :width="size" :height="size" alt="" />
</template>
