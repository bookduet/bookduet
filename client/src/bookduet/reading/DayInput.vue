<script setup lang="ts">
import { useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { Input } from '@/components/ui/input'

/** A day that was, as "2026-12-18", or nothing when the reader doesn't know it. */
const day = defineModel<string>({ required: true })
const { t } = useI18n()
const id = useId()
const now = new Date()
const today = [now.getFullYear(), now.getMonth() + 1, now.getDate()].map((part) => String(part).padStart(2, '0')).join('-')
</script>

<template>
  <div class="flex flex-col gap-1.5">
    <label :for="id" class="text-sm font-medium text-foreground">{{ t('bookduet.reading.finishedOn') }}</label>
    <Input :id="id" v-model="day" type="date" min="1900-01-01" :max="today" class="w-auto self-start" :aria-describedby="`${id}-hint`" />
    <p :id="`${id}-hint`" class="text-xs text-muted-foreground">{{ t('bookduet.reading.dayHint') }}</p>
  </div>
</template>
