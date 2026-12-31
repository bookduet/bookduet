<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Plus } from '@lucide/vue'
import type { VoiceSettings } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import VoiceRow from './VoiceRow.vue'

type Voice = VoiceSettings['voices'][number]

const props = defineProps<{ language: string; voices: Voice[]; speaking: string | null; isOff: boolean; isBusy: boolean }>()
const emit = defineEmits<{ sample: [voice: Voice]; offer: [voice: Voice, isOffered: boolean] }>()
const { t } = useI18n()

/** The usual ones stay in the list when they are off, so that they are easy to find again. What can't be heard here is last. */
const listed = computed(() => {
  const all = props.voices.filter(({ isUsual, isOffered }) => isUsual || isOffered)
  return [...all.filter(({ missing }) => !missing), ...all.filter(({ missing }) => missing)]
})
const more = computed(() => props.voices.filter((voice) => !listed.value.includes(voice)))
const first = computed(() => props.voices.find(({ isOffered, missing }) => isOffered && !missing))
const isAdding = ref(false)

/** A language calls itself by its own name. */
const name = computed(() => {
  const own = new Intl.DisplayNames([props.language], { type: 'language' }).of(props.language) ?? props.language
  return own.charAt(0).toLocaleUpperCase(props.language) + own.slice(1)
})
</script>

<template>
  <section class="settings-card h-fit">
    <div class="settings-card-header min-h-13">
      <h3 class="settings-label" :lang="language">{{ name }}</h3>
      <Button v-if="more.length > 0" type="button" variant="ghost" size="sm" :aria-expanded="isAdding" @click="isAdding = !isAdding">
        <Plus class="size-4" />
        {{ t('bookduet.voices.add') }}
      </Button>
    </div>
    <ul class="divide-y divide-border">
      <VoiceRow
        v-for="voice in listed"
        :key="voice.id"
        :voice="voice"
        :is-first="voice === first"
        :is-speaking="speaking === voice.id"
        :is-off="isOff"
        @sample="emit('sample', voice)"
      >
        <ToggleSwitch
          :model-value="voice.isOffered"
          :disabled="isOff || isBusy"
          :aria-label="t('bookduet.voices.offer', { name: voice.name })"
          @update:model-value="emit('offer', voice, $event)"
        />
      </VoiceRow>
    </ul>
    <ul v-if="isAdding && more.length > 0" class="divide-y divide-border bg-muted/40" :aria-label="t('bookduet.voices.add')">
      <VoiceRow
        v-for="voice in more"
        :key="voice.id"
        :voice="voice"
        :is-speaking="speaking === voice.id"
        :is-off="isOff"
        @sample="emit('sample', voice)"
      >
        <Button
          type="button"
          variant="outline"
          size="sm"
          :disabled="isOff || isBusy"
          :aria-label="t('bookduet.voices.addOne', { name: voice.name })"
          @click="emit('offer', voice, true)"
        >
          {{ t('bookduet.voices.addShort') }}
        </Button>
      </VoiceRow>
    </ul>
  </section>
</template>
