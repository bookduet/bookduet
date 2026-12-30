<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { ReadBook, ReadBookChange, ShownBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import FindBook from '../FindBook.vue'
import FormDialog from '../FormDialog.vue'
import DayInput from './DayInput.vue'

/** Puts right the day of a book from a history, or which book it is. */
const props = defineProps<{ book: ReadBook | null; what: 'date' | 'match'; busy: boolean }>()
const emit = defineEmits<{ close: []; change: [change: ReadBookChange] }>()
const { t } = useI18n()
/** Which book it is goes by what the history says: what it was taken for may be another one. */
const called = computed(() => (props.what === 'match' && props.book?.inHistory) || props.book)
const day = ref('')
const chosen = ref<Pick<ShownBook, 'key' | 'title' | 'author'> | null>(null)

watch(
  () => props.book,
  (book) => {
    day.value = book?.on ?? ''
    chosen.value = null
  },
)

function handleSubmit() {
  if (props.what === 'date') emit('change', { finishedOn: day.value || null })
  else if (chosen.value) emit('change', { key: chosen.value.key })
}
</script>

<template>
  <FormDialog
    :open="book !== null"
    :title="t(what === 'date' ? 'bookduet.reading.fixDate' : 'bookduet.reading.whichBook')"
    :description="[called?.title, called?.author].filter(Boolean).join(', ')"
    :busy="busy"
    @close="emit('close')"
    @submit="handleSubmit"
  >
    <DayInput v-if="what === 'date'" v-model="day" />
    <FindBook v-else v-model="chosen" :typed="called?.title" />
    <template #buttons>
      <Button type="button" variant="outline" @click="emit('close')">{{ t('common.cancel') }}</Button>
      <Button type="submit" :disabled="busy || (what === 'match' && !chosen)">{{ t('common.save') }}</Button>
    </template>
  </FormDialog>
</template>
