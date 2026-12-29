<script setup lang="ts">
import logo from './logo.webp'

withDefaults(defineProps<{ size?: number }>(), { size: 24 })
</script>

<template>
  <img :src="logo" :width="size" :height="size" alt="" />
</template>
