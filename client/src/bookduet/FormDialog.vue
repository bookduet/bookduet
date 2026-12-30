<script setup lang="ts">
import { DialogContent, DialogDescription, DialogOverlay, DialogPortal, DialogRoot, DialogTitle } from 'reka-ui'

/** A dialog over the page. Its form is sent with Enter too. */
defineProps<{ open: boolean; title: string; description?: string; busy?: boolean }>()
const emit = defineEmits<{ close: []; submit: [] }>()

function handleOpenChange(isOpen: boolean) {
  if (!isOpen) emit('close')
}
</script>

<template>
  <DialogRoot :open="open" @update:open="handleOpenChange">
    <DialogPortal>
      <DialogOverlay class="fixed inset-0 z-[70] bg-scrim" />
      <DialogContent
        aria-modal="true"
        class="fixed top-1/2 left-1/2 z-[70] flex max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 flex-col rounded-lg border border-border bg-card shadow-xl focus-visible:outline-none"
        v-bind="description ? {} : { 'aria-describedby': undefined }"
      >
        <form class="flex min-h-0 flex-col gap-4 overflow-y-auto p-6" :aria-busy="busy" @submit.prevent="emit('submit')">
          <div>
            <DialogTitle class="text-lg font-semibold text-foreground">{{ title }}</DialogTitle>
            <DialogDescription v-if="description" class="mt-1 text-sm text-muted-foreground">{{ description }}</DialogDescription>
          </div>
          <slot />
          <div class="flex flex-wrap justify-end gap-2"><slot name="buttons" /></div>
        </form>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>
