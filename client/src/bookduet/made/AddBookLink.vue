<script setup lang="ts">
import { computed, onMounted, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterLink } from 'vue-router'
import { AudioLines } from '@lucide/vue'
import { type BookDetail, EBOOK_FORMAT_LIST } from '@bookorbit/types'
import { useOfferedVoices } from '../voices/useOfferedVoices'
import { whyNot } from './readable'

/** On a book's own page. Not there when the server has no voices, or the book no words: an audiobook, a comic. */
const props = defineProps<{ book: Pick<BookDetail, 'id' | 'files' | 'language'> }>()
const { t } = useI18n()
const reasonId = useId()
const { answer, load } = useOfferedVoices()
const voices = computed(() => answer.value?.voices ?? [])
const isText = computed(() => props.book.files.some(({ format }) => (EBOOK_FORMAT_LIST as readonly (string | null)[]).includes(format)))
const why = computed(() => whyNot(props.book, voices.value))

onMounted(load)
</script>

<template>
  <div v-if="voices.length && isText">
    <component
      :is="why ? 'button' : RouterLink"
      v-bind="why ? { type: 'button', disabled: true, 'aria-describedby': reasonId } : { to: { name: 'bookduet-made', query: { book: book.id } } }"
      class="flex h-9 w-full items-center justify-center gap-2 rounded-md border border-input bg-background text-sm transition-colors hover:bg-muted disabled:pointer-events-none disabled:opacity-50"
    >
      <AudioLines class="size-4" aria-hidden="true" />
      {{ t('bookduet.made.add.withVoice') }}
    </component>
    <p v-if="why" :id="reasonId" class="mt-1 text-xs text-muted-foreground">{{ t(`bookduet.made.add.why.${why}`) }}</p>
  </div>
</template>
