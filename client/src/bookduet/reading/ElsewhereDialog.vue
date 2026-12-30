<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { SaidBook, ShownBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import PersonalRatingStars from '@/features/book/components/PersonalRatingStars.vue'
import FindBook from '../FindBook.vue'
import FormDialog from '../FormDialog.vue'
import { send } from '../useAnswer'
import DayInput from './DayInput.vue'

/** A book that the reader read somewhere else: one that is found, or only its name. */
const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; added: [title: string] }>()
const { t } = useI18n()

const chosen = ref<Pick<ShownBook, 'key' | 'title' | 'author'> | null>(null)
const typed = ref('')
const author = ref('')
const day = ref('')
const stars = ref<number | null>(null)
const isBusy = ref(false)
const isFailed = ref(false)
const title = computed(() => chosen.value?.title ?? typed.value.trim())

watch(
  () => props.open,
  () => {
    chosen.value = null
    for (const each of [typed, author, day]) each.value = ''
    stars.value = null
    isFailed.value = false
  },
)

async function handleSubmit() {
  if (!title.value || isBusy.value) return
  isBusy.value = true
  const name = chosen.value ? { key: chosen.value.key } : { title: title.value, author: author.value.trim() }
  const book: SaidBook = { ...name, finishedOn: day.value || null, stars: stars.value }
  const isDone = await send('/api/v1/bookduet/reading/finished', 'POST', book)
  isBusy.value = false
  isFailed.value = !isDone
  if (isDone) emit('added', title.value)
}
</script>

<template>
  <FormDialog
    :open="open"
    :title="t('bookduet.reading.elsewhere')"
    :description="t('bookduet.reading.elsewhereHint')"
    :busy="isBusy"
    @close="emit('close')"
    @submit="handleSubmit"
  >
    <FindBook v-model="chosen" v-model:typed="typed" />
    <Input
      v-if="!chosen && typed.trim()"
      v-model="author"
      autocomplete="off"
      maxlength="200"
      :aria-label="t('bookduet.reading.authorIfUnknown')"
      :placeholder="t('bookduet.reading.authorIfUnknown')"
    />
    <DayInput v-model="day" />
    <div class="flex items-center gap-3">
      <span class="text-sm font-medium text-foreground">{{ t('bookduet.reading.yourStars') }}</span>
      <PersonalRatingStars :rating="stars" interactive :size="18" @rate="stars = $event" />
    </div>
    <p v-if="isFailed" role="alert" class="text-sm text-destructive">{{ t('bookduet.discover.notSaved') }}</p>
    <template #buttons>
      <Button type="button" variant="outline" @click="emit('close')">{{ t('common.cancel') }}</Button>
      <Button type="submit" :disabled="!title || isBusy">{{ t('bookduet.reading.add') }}</Button>
    </template>
  </FormDialog>
</template>
