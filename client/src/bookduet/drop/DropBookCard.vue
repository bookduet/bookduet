<script setup lang="ts">
import { computed, ref } from 'vue'
import type { DropBook } from '@bookorbit/types'
import { useCoverVersions } from '@/features/book/composables/useCoverVersions'

const props = defineProps<{ label: string; book: DropBook }>()

const { coverUrl } = useCoverVersions()
const isWithoutCover = ref(false)
const cover = computed(() => coverUrl(props.book.id))
const about = computed(() => [props.book.authors.join(', '), props.book.formats.join(', ').toUpperCase()].filter(Boolean))

function handleNoCover() {
  isWithoutCover.value = true
}
</script>

<template>
  <div class="flex min-w-0 flex-1 gap-3">
    <div class="h-24 w-16 shrink-0 overflow-hidden rounded bg-muted">
      <img v-if="!isWithoutCover" :src="cover" alt="" class="size-full object-contain" loading="lazy" @error="handleNoCover" />
    </div>
    <div class="min-w-0">
      <p class="text-xs text-muted-foreground">{{ label }}</p>
      <RouterLink :to="{ name: 'book-detail', params: { bookId: book.id } }" class="font-medium break-words text-foreground hover:underline">
        {{ book.title }}
      </RouterLink>
      <p v-for="line in about" :key="line" class="text-sm break-words text-muted-foreground">{{ line }}</p>
    </div>
  </div>
</template>
