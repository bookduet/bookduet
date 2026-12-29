<script setup lang="ts">
import { nextTick, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { AudioLines } from '@lucide/vue'
import type { MadeBook } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import CorrectedWords from './CorrectedWords.vue'
import MadeRow from './MadeRow.vue'
import { useMadeBooks } from './useMadeBooks'

const { t } = useI18n()
const { books, failed, isBusy, nameOf, change } = useMadeBooks()

/** The one whose sound is about to go. */
const leaving = ref<MadeBook | null>(null)

const done = ref('')
const doneLine = useTemplateRef('doneLine')

async function send({ key, title }: MadeBook, how: 'stop' | 'go' | 'take') {
  done.value = ''
  if (await change(key, how)) done.value = t(`bookduet.made.done.${how}`, { title })
  else toast.error(t('bookduet.made.errors.save'))
}

async function handleChange(book: MadeBook, how: 'stop' | 'go' | 'take') {
  if (isBusy.value) return
  done.value = ''
  if (how === 'take') leaving.value = book
  else await send(book, how)
}

async function handleTake() {
  if (leaving.value) await send(leaving.value, 'take')
  leaving.value = null
}

/** The button that opened the dialog may be gone with its book. */
async function handleClosed(event: Event) {
  if (!done.value) return
  event.preventDefault()
  await nextTick()
  doneLine.value?.focus()
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-4xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.made.title')" :icon="AudioLines" />

    <p v-if="failed" role="alert" class="text-destructive">{{ t('bookduet.made.errors.load') }}</p>

    <p ref="doneLine" role="status" tabindex="-1" class="text-sm text-foreground empty:-mb-4">{{ done }}</p>

    <template v-if="books">
      <p class="text-muted-foreground">{{ t('bookduet.made.intro') }}</p>
      <p v-if="books.length === 0" class="text-foreground">{{ t('bookduet.made.nothing') }}</p>
      <ul v-else class="divide-y divide-border overflow-hidden rounded-lg border border-border bg-card">
        <MadeRow
          v-for="book in books"
          :key="book.key"
          :book="book"
          :voice="nameOf(book.voice)"
          :is-busy="isBusy"
          @change="handleChange(book, $event)"
        />
      </ul>
    </template>

    <CorrectedWords />

    <ConfirmDialog
      :open="leaving !== null"
      :title="t('bookduet.made.sure', { title: leaving?.title ?? '' })"
      :description="t('bookduet.made.sureHint')"
      :confirm-label="t('bookduet.made.take')"
      :busy="isBusy"
      @confirm="handleTake"
      @cancel="leaving = null"
      @close-auto-focus="handleClosed"
    />
  </div>
</template>
