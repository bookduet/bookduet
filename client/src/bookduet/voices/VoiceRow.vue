<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Play, Square } from '@lucide/vue'
import type { VoiceSettings } from '@bookorbit/types'
import { GUIDE_URL } from '@/bookduet/brand/brand'
import { Button } from '@/components/ui/button'

const props = defineProps<{ voice: VoiceSettings['voices'][number]; isFirst?: boolean; isSpeaking: boolean; isOff: boolean }>()
const emit = defineEmits<{ sample: [] }>()
const { t } = useI18n()

const about = computed(() => {
  const { about, missing } = props.voice
  if (missing) return t(missing === 'card' ? 'bookduet.voices.needsCard' : 'bookduet.voices.needsModel', { about })
  return props.isFirst ? t('bookduet.voices.first', { about }) : about
})
const label = computed(() => (props.isSpeaking ? t('bookduet.voices.stop') : t('bookduet.voices.listen', { name: props.voice.name })))
</script>

<template>
  <li class="flex items-center gap-3 px-4 py-3 md:px-5">
    <Button type="button" variant="ghost" size="icon" :aria-label="label" :title="label" :disabled="isOff || !!voice.missing" @click="emit('sample')">
      <component :is="isSpeaking ? Square : Play" class="size-4 text-primary" />
    </Button>
    <div class="min-w-0 flex-1">
      <p class="settings-label" :class="{ 'opacity-60': voice.missing }">{{ voice.name }}</p>
      <p class="settings-hint">{{ about }}</p>
    </div>
    <a
      v-if="voice.missing"
      :href="`${GUIDE_URL}#give-the-server-voices`"
      target="_blank"
      rel="noopener"
      class="shrink-0 text-sm text-primary hover:underline"
    >
      {{ t('bookduet.voices.how') }}
    </a>
    <slot v-else />
  </li>
</template>
