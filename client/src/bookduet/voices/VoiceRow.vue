<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Play, Square } from '@lucide/vue'
import type { ServerVoice } from '@bookorbit/types'
import { Button } from '@/components/ui/button'

const props = defineProps<{ voice: ServerVoice; isFirst?: boolean; isSpeaking: boolean; isOff: boolean }>()
const emit = defineEmits<{ sample: [] }>()
const { t } = useI18n()

const about = computed(() => (props.isFirst ? t('bookduet.voices.first', { about: props.voice.about }) : props.voice.about))
const label = computed(() => (props.isSpeaking ? t('bookduet.voices.stop') : t('bookduet.voices.listen', { name: props.voice.name })))
</script>

<template>
  <li class="flex items-center gap-3 px-4 py-3 md:px-5">
    <Button type="button" variant="ghost" size="icon" :aria-label="label" :title="label" :disabled="isOff" @click="emit('sample')">
      <component :is="isSpeaking ? Square : Play" class="size-4 text-primary" />
    </Button>
    <div class="min-w-0 flex-1">
      <p class="settings-label">{{ voice.name }}</p>
      <p class="settings-hint">{{ about }}</p>
    </div>
    <slot />
  </li>
</template>
