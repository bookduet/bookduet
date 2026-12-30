<script setup lang="ts">
import { useId } from 'vue'
import type { HomePart } from '@bookorbit/types'
import ListState from '../ListState.vue'
import { HALF, WHOLE } from './parts'
import { useShown } from './useHome'

/** The frame of a part of Home. */
const props = withDefaults(
  defineProps<{ part: HomePart; title: string; hint?: string; wide?: boolean; isLoading?: boolean; failed?: string | boolean | null }>(),
  { hint: '' },
)
const emit = defineEmits<{ again: [] }>()
const titleId = useId()
useShown(() => props.part)
</script>

<template>
  <section
    class="flex flex-col rounded-lg border border-border bg-card p-4"
    :class="wide ? WHOLE : HALF"
    :aria-labelledby="titleId"
    :aria-busy="isLoading"
  >
    <div class="mb-3 flex min-h-8 items-center gap-2">
      <h2 :id="titleId" class="min-w-0 font-semibold break-words text-foreground">
        {{ title }}
        <span v-if="hint" class="ms-1 text-sm font-normal text-muted-foreground">{{ hint }}</span>
      </h2>
      <div class="ms-auto flex shrink-0 items-center gap-1 text-sm"><slot name="side" /></div>
    </div>
    <div v-if="failed" class="text-sm"><ListState :failed="failed" :is-loading="false" @again="emit('again')" /></div>
    <div v-else-if="isLoading" class="animate-pulse rounded bg-muted" :class="wide ? 'h-52' : 'h-36'">
      <span class="sr-only"><ListState :failed="null" is-loading /></span>
    </div>
    <slot v-else />
  </section>
</template>
