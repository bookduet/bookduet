<script setup lang="ts">
import type { ShownBook } from '@bookorbit/types'
import BookTile from './BookTile.vue'

defineProps<{ books: ShownBook[] }>()
</script>

<template>
  <ul class="grid grid-cols-[repeat(auto-fill,minmax(min(8rem,100%),1fr))] gap-x-5 gap-y-6">
    <BookTile v-for="book in books" :key="book.key" :book="book" />
  </ul>
</template>
