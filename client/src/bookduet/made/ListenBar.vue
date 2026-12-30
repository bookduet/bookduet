<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { Pause, Play, SkipBack, SkipForward, X } from '@lucide/vue'
import type { MadeBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'

defineProps<{ book: MadeBook; chapter: number; sentence: string; isOn: boolean; failed: boolean }>()
const emit = defineEmits<{ turn: []; step: [by: 1 | -1]; chapter: [number: number]; close: [] }>()
const { t } = useI18n()
</script>

<template>
  <section
    :aria-label="t('bookduet.made.listening.title', { title: book.title })"
    class="sticky bottom-[max(0.5rem,var(--tts-mini-player-clearance,0px))] z-30 flex flex-col gap-2 rounded-lg border border-border bg-card px-4 py-3 shadow-xl"
  >
    <div class="flex items-center gap-3">
      <p class="min-w-0 flex-1 truncate font-medium text-foreground">{{ book.title }}</p>
      <Button type="button" variant="ghost" size="icon" :aria-label="t('bookduet.made.listening.close')" @click="emit('close')">
        <X class="size-4" aria-hidden="true" />
      </Button>
    </div>
    <p class="line-clamp-3 min-h-10 text-sm text-foreground" dir="auto">{{ sentence }}</p>
    <p v-if="failed" role="alert" class="text-sm text-destructive">{{ t('bookduet.made.listening.failed') }}</p>
    <div class="flex flex-wrap items-center gap-2">
      <Button type="button" variant="ghost" size="icon" :aria-label="t('bookduet.made.listening.back')" @click="emit('step', -1)">
        <SkipBack class="size-4" aria-hidden="true" />
      </Button>
      <Button
        type="button"
        size="icon"
        :aria-label="isOn ? t('bookduet.made.listening.pause') : t('bookduet.made.listening.play')"
        @click="emit('turn')"
      >
        <component :is="isOn ? Pause : Play" class="size-4" aria-hidden="true" />
      </Button>
      <Button type="button" variant="ghost" size="icon" :aria-label="t('bookduet.made.listening.forward')" @click="emit('step', 1)">
        <SkipForward class="size-4" aria-hidden="true" />
      </Button>
      <select
        :value="chapter"
        :aria-label="t('bookduet.made.listening.chapter')"
        class="select-field ms-auto max-w-full min-w-0 sm:max-w-72"
        @change="emit('chapter', Number(($event.target as HTMLSelectElement).value))"
      >
        <option v-for="(one, at) in book.chapters" :key="at" :value="at" :disabled="one.sentences === 0">
          {{ one.title || t('bookduet.made.listening.numbered', { number: at + 1 }) }}
        </option>
      </select>
    </div>
  </section>
</template>
