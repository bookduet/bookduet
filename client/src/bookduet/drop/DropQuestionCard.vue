<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { DropQuestion } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import DropBookCard from './DropBookCard.vue'

const props = defineProps<{ question: DropQuestion; isBusy: boolean }>()
const emit = defineEmits<{ answer: [id: number, same: boolean] }>()

const { t } = useI18n()

/** Said aloud, the buttons of several questions would all be the same. */
const named = (answer: 'same' | 'different') => `${t(`bookduet.drop.${answer}`)}: ${props.question.dropped.title}`

function handleSame() {
  emit('answer', props.question.id, true)
}

function handleDifferent() {
  emit('answer', props.question.id, false)
}
</script>

<template>
  <li tabindex="-1" class="rounded-lg outline-none focus-visible:border-ring border border-border bg-card p-4" data-testid="drop-question">
    <div class="flex flex-col gap-4 sm:flex-row">
      <DropBookCard :label="t('bookduet.drop.recording')" :book="question.dropped" />
      <DropBookCard :label="t('bookduet.drop.book')" :book="question.other" />
    </div>
    <div class="mt-4 flex flex-wrap gap-2">
      <Button size="sm" :disabled="isBusy" :aria-label="named('same')" @click="handleSame">{{ t('bookduet.drop.same') }}</Button>
      <Button size="sm" variant="outline" :disabled="isBusy" :aria-label="named('different')" @click="handleDifferent">{{
        t('bookduet.drop.different')
      }}</Button>
    </div>
  </li>
</template>
