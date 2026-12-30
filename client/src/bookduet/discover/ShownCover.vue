<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { ShownBook } from '@bookorbit/types'
import { useCoverVersions } from '@/features/book/composables/useCoverVersions'

/** The reader's own cover, else the one that a site shows, else the title. */
const props = defineProps<{ book: Pick<ShownBook, 'title' | 'cover' | 'bookId'>; plain?: boolean }>()

const { coverUrl } = useCoverVersions()
const covers = computed(() => [props.book.bookId ? coverUrl(props.book.bookId) : null, props.book.cover].filter((cover) => !!cover))
const at = ref(0)
const cover = computed(() => covers.value[at.value])

watch(covers, (now, before) => {
  if (now.join() !== before.join()) at.value = 0
})

function handleNoCover() {
  at.value++
}
</script>

<template>
  <span class="flex aspect-2/3 w-full items-center justify-center overflow-hidden rounded bg-muted">
    <img v-if="cover" :src="cover" alt="" class="size-full object-cover" loading="lazy" referrerpolicy="no-referrer" @error="handleNoCover" />
    <span v-else-if="!plain" class="line-clamp-4 p-2 text-center font-serif text-sm text-muted-foreground" aria-hidden="true">{{ book.title }}</span>
  </span>
</template>
