<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Select } from '@/components/ui/select'
import { nameOfSource } from '../whence'

const props = defineProps<{ sources: readonly string[] }>()
/** Empty for all of them. */
const chosen = defineModel<string>({ required: true })
const { t } = useI18n()
/** The chosen one stays there, even when it has nothing just now. */
const all = computed(() => [...new Set([...props.sources, ...(chosen.value ? [chosen.value] : [])])])
</script>

<template>
  <Select v-model="chosen" :aria-label="t('bookduet.reading.sources')" class="w-auto max-w-full">
    <option value="">{{ t('bookduet.reading.allSources') }}</option>
    <option v-for="source in all" :key="source" :value="source">{{ nameOfSource(source) }}</option>
  </Select>
</template>
