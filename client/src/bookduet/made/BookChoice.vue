<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { formatList } from '@/i18n/formatters'
import BookCoverImage from '@/features/book/components/BookCoverImage.vue'
import type { Choice } from './useAdding'

defineProps<{ book: Choice; isChosen: boolean; reason: string | null; isBusy: boolean }>()
const emit = defineEmits<{ choose: [] }>()
const { t } = useI18n()
</script>

<template>
  <label
    class="flex items-center gap-3 rounded-md border px-2.5 py-2 has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-ring"
    :class="[isChosen && !reason ? 'border-primary bg-primary/5' : 'border-border', reason ? 'cursor-not-allowed' : 'cursor-pointer hover:bg-muted']"
  >
    <input
      type="radio"
      name="book-for-a-voice"
      class="shrink-0 accent-primary focus-visible:outline-none"
      :checked="isChosen && !reason"
      :disabled="isBusy || reason !== null"
      @change="emit('choose')"
    />
    <span class="h-12 w-8 shrink-0 overflow-hidden rounded-xs bg-muted" :class="{ 'opacity-50': reason }">
      <BookCoverImage v-if="book.coverVersion" :book-id="book.id" :version="book.coverVersion" class="size-full object-cover" />
    </span>
    <span class="min-w-0 flex-1">
      <span class="block text-sm font-medium break-words" :class="reason ? 'text-muted-foreground' : 'text-foreground'">
        {{ book.title || t('book.untitled') }}
      </span>
      <span v-if="book.authors.length" class="block truncate text-xs text-muted-foreground">{{ formatList(book.authors) }}</span>
      <span class="block text-xs text-muted-foreground">{{ reason ?? formatList(book.formats) }}</span>
    </span>
  </label>
</template>
