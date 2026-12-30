<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Loader2, Search } from '@lucide/vue'
import { DialogContent, DialogDescription, DialogOverlay, DialogPortal, DialogRoot, DialogTitle } from 'reka-ui'
import type { ServerVoice } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import { useMergeBookPicker } from '@/features/book/composables/useMergeBookPicker'
import BookChoice from './BookChoice.vue'
import { voicesFor, whyNot } from './readable'
import { type Choice, choiceOf, useAdding } from './useAdding'

const props = defineProps<{
  open: boolean
  voices: readonly ServerVoice[]
  /** The book whose page led here. */
  first: number | null
}>()
const emit = defineEmits<{ added: [key: string, title: string]; close: []; closeAutoFocus: [event: Event] }>()

const { t } = useI18n()
const id = useId()
const picker = useMergeBookPicker()
const { book, isBusy, wrong, choose, open: openBook, add } = useAdding()

const isSearching = computed(() => picker.query.value.trim().length > 0)
const found = computed<Choice[]>(() => {
  if (isSearching.value) return picker.results.value.map(choiceOf)
  return book.value ? [book.value] : []
})
const reasonOf = (one: Choice) => {
  const why = whyNot(one, props.voices)
  return why && t(`bookduet.made.add.why.${why}`)
}

const fitting = computed(() => (book.value ? voicesFor(book.value, props.voices) : []))
const chosenVoice = ref('')
/** The usual one comes first, until the reader takes another that speaks the language of the book too. */
const voice = computed(() => fitting.value.find((one) => one.id === chosenVoice.value)?.id ?? fitting.value[0]?.id)
const atNight = ref(false)
const canAdd = computed(() => !!book.value && !reasonOf(book.value) && !!voice.value)

const status = computed(() => {
  if (isBusy.value) return t('bookduet.made.add.reading')
  if (picker.searching.value) return t('common.loading')
  if (isSearching.value && !picker.failed.value && !found.value.length) return t('bookduet.made.add.nothing')
  return ''
})
const problem = computed(() => {
  if (picker.failed.value) return t('bookduet.made.add.failed')
  if (!wrong.value) return ''
  if (wrong.value === 'save') return t('bookduet.made.errors.save')
  return wrong.value === 'load' ? t('bookduet.made.add.notFound') : t(`bookduet.made.add.why.${wrong.value}`)
})

watch(
  () => props.open,
  (isOpen) => {
    picker.reset()
    choose(null)
    atNight.value = false
    if (isOpen && props.first !== null) void openBook(props.first)
  },
  { immediate: true },
)

function handleSearch(term: string | number) {
  choose(null)
  picker.search(null, String(term))
}

function handleOpenChange(isOpen: boolean) {
  if (!isOpen && !isBusy.value) emit('close')
}

async function handleAdd() {
  if (!book.value || !voice.value || !canAdd.value) return
  const title = book.value.title || t('book.untitled')
  const key = await add(voice.value, atNight.value)
  if (key) emit('added', key, title)
}
</script>

<template>
  <DialogRoot :open="open" @update:open="handleOpenChange">
    <DialogPortal>
      <DialogOverlay class="fixed inset-0 z-[70] bg-scrim" />
      <DialogContent
        aria-modal="true"
        class="fixed top-1/2 left-1/2 z-[70] flex max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 flex-col rounded-lg border border-border bg-card shadow-xl focus-visible:outline-none"
        @close-auto-focus="emit('closeAutoFocus', $event)"
      >
        <form class="flex min-h-0 flex-col gap-4 p-6" @submit.prevent="handleAdd">
          <div>
            <DialogTitle class="text-lg font-semibold text-foreground">{{ t('bookduet.made.add.title') }}</DialogTitle>
            <DialogDescription class="mt-1 text-sm text-muted-foreground">{{ t('bookduet.made.add.hint') }}</DialogDescription>
          </div>

          <div class="relative">
            <Search class="pointer-events-none absolute start-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
            <Input
              :model-value="picker.query.value"
              type="search"
              class="ps-9"
              autocomplete="off"
              maxlength="200"
              :disabled="isBusy"
              :aria-label="t('bookduet.made.add.search')"
              :placeholder="t('bookduet.made.add.search')"
              @update:model-value="handleSearch"
              @keydown.enter.prevent
            />
          </div>

          <ul v-if="found.length" class="min-h-24 space-y-1.5 overflow-y-auto p-0.5">
            <li v-for="one in found" :key="one.id">
              <BookChoice :book="one" :is-chosen="one.id === book?.id" :reason="reasonOf(one)" :is-busy="isBusy" @choose="choose(one)" />
            </li>
          </ul>

          <template v-if="canAdd">
            <div class="flex items-center justify-between gap-4">
              <label :for="`${id}-voice`" class="text-sm font-medium text-foreground">{{ t('bookduet.made.add.voice') }}</label>
              <select
                :id="`${id}-voice`"
                :value="voice"
                :disabled="isBusy"
                class="select-field min-w-0"
                @change="chosenVoice = ($event.target as HTMLSelectElement).value"
              >
                <option v-for="one in fitting" :key="one.id" :value="one.id">{{ one.name }}: {{ one.about }}</option>
              </select>
            </div>
            <div class="flex items-center justify-between gap-4">
              <div>
                <p class="text-sm font-medium text-foreground">{{ t('bookduet.made.add.night') }}</p>
                <p class="text-xs text-muted-foreground">{{ t('bookduet.made.add.nightHint') }}</p>
              </div>
              <ToggleSwitch v-model="atNight" :disabled="isBusy" :aria-label="t('bookduet.made.add.night')" />
            </div>
          </template>

          <p role="status" class="flex items-center gap-2 text-sm text-muted-foreground empty:hidden">
            <Loader2 v-if="isBusy" class="size-3.5 animate-spin motion-reduce:animate-none" aria-hidden="true" />{{ status }}
          </p>
          <p v-if="problem" role="alert" class="text-sm text-destructive">{{ problem }}</p>

          <div class="flex justify-end gap-2">
            <Button type="button" variant="outline" :disabled="isBusy" @click="emit('close')">{{ t('common.cancel') }}</Button>
            <Button type="submit" :disabled="!canAdd || isBusy">{{ t('bookduet.made.add.send') }}</Button>
          </div>
        </form>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>
