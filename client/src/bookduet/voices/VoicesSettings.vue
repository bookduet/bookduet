<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import type { VoiceSettings, VoiceSettingsUpdate } from '@bookorbit/types'
import { GUIDE_URL } from '@/bookduet/brand/brand'
import LoadErrorPanel from '@/components/LoadErrorPanel.vue'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import { useVoiceSample, useVoiceSettings } from './useVoiceSettings'
import VoicesOfLanguage from './VoicesOfLanguage.vue'

const SPACES = [5, 10, 20, 50, 100, 200, 500, 1000]
const GIGABYTE = 1e9

const { t, locale } = useI18n()
const { settings, failed, isBusy, load, change } = useVoiceSettings()
const { speaking, listen, stop } = useVoiceSample()

const languages = computed(() => [...new Set(settings.value?.voices.map(({ language }) => language))])
const spaces = computed(() => [...new Set([...SPACES, settings.value?.gigabytes ?? SPACES[0]!])].sort((one, other) => one - other))
const inGigabytes = (count: number) =>
  new Intl.NumberFormat(locale.value, { style: 'unit', unit: 'gigabyte', maximumFractionDigits: count < 10 ? 1 : 0 }).format(count)
const space = computed(() =>
  t('bookduet.voices.spaceHint', {
    used: inGigabytes((settings.value?.usedBytes ?? 0) / GIGABYTE),
    all: inGigabytes(settings.value?.gigabytes ?? 0),
  }),
)
const ofLanguage = (language: string) => settings.value?.voices.filter((voice) => voice.language === language) ?? []

async function choose(what: Partial<VoiceSettingsUpdate>) {
  if (what.isOn === false) stop()
  if (!(await change(what))) toast.error(t('bookduet.voices.errors.save'))
}

function handleOffer({ id }: VoiceSettings['voices'][number], isOffered: boolean) {
  const voices = settings.value?.voices.filter((voice) => (voice.id === id ? isOffered : voice.isOffered)) ?? []
  void choose({ voices: voices.map((voice) => voice.id) })
}

async function handleSample({ id, name }: VoiceSettings['voices'][number]) {
  if (speaking.value === id) stop()
  else if (!(await listen(id))) toast.error(t('bookduet.voices.errors.sample', { name }))
}

function handleSpace(event: Event) {
  void choose({ gigabytes: Number((event.target as HTMLSelectElement).value) })
}
</script>

<template>
  <LoadErrorPanel v-if="failed" :message="t('bookduet.voices.errors.load')" @retry="load" />
  <p v-else-if="!settings" role="status" class="settings-loading-state">{{ t('common.loading') }}</p>

  <div v-else-if="!settings.isSetUp" class="settings-empty-state">
    <p class="settings-label">{{ t('bookduet.voices.none') }}</p>
    <p class="settings-hint mt-1">{{ t('bookduet.voices.noneHint') }}</p>
    <a :href="`${GUIDE_URL}#give-the-server-voices`" target="_blank" rel="noopener" class="mt-3 inline-block text-sm text-primary hover:underline">
      {{ t('bookduet.voices.how') }}
    </a>
  </div>

  <div v-else class="flex flex-col gap-4">
    <div class="settings-card">
      <div class="settings-row">
        <div class="min-w-0 settings-prose">
          <p class="settings-label">{{ t('bookduet.voices.on') }}</p>
          <p class="settings-hint">{{ t('bookduet.voices.onHint') }}</p>
        </div>
        <ToggleSwitch
          :model-value="settings.isOn"
          :disabled="isBusy"
          :aria-label="t('bookduet.voices.on')"
          @update:model-value="choose({ isOn: $event })"
        />
      </div>
    </div>

    <div class="grid gap-4 md:grid-cols-2" :class="{ 'opacity-60': !settings.isOn }">
      <VoicesOfLanguage
        v-for="language in languages"
        :key="language"
        :language="language"
        :voices="ofLanguage(language)"
        :speaking="speaking"
        :is-off="!settings.isOn"
        :is-busy="isBusy"
        @sample="handleSample"
        @offer="handleOffer"
      />
    </div>

    <div class="settings-card">
      <div class="settings-row">
        <div class="min-w-0 settings-prose">
          <p class="settings-label">{{ t('bookduet.voices.night') }}</p>
          <p class="settings-hint">{{ t('bookduet.voices.nightHint') }}</p>
        </div>
        <ToggleSwitch
          :model-value="settings.onlyAtNight"
          :disabled="isBusy"
          :aria-label="t('bookduet.voices.night')"
          @update:model-value="choose({ onlyAtNight: $event })"
        />
      </div>
      <div class="settings-row">
        <div class="min-w-0 settings-prose">
          <label for="voices-space" class="settings-label">{{ t('bookduet.voices.space') }}</label>
          <p class="settings-hint">{{ space }}</p>
        </div>
        <select id="voices-space" :value="settings.gigabytes" :disabled="isBusy" class="select-field w-full md:w-32" @change="handleSpace">
          <option v-for="each in spaces" :key="each" :value="each">{{ inGigabytes(each) }}</option>
        </select>
      </div>
    </div>
  </div>
</template>
