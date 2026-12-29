<script setup lang="ts">
import { computed } from 'vue'
import { WORDMARK } from './wordmark'

const props = withDefaults(defineProps<{ height?: number }>(), { height: 16 })

const width = computed(() => Math.round((props.height * WORDMARK.width) / WORDMARK.height))
</script>

<template>
  <svg xmlns="http://www.w3.org/2000/svg" :width="width" :height="height" :viewBox="`0 0 ${WORDMARK.width} ${WORDMARK.height}`" aria-hidden="true">
    <path :d="WORDMARK.book" class="fill-current" />
    <path :d="WORDMARK.duet" class="fill-primary" />
  </svg>
</template>
