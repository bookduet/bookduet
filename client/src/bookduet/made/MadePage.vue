<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { useRoute, useRouter } from 'vue-router'
import { AudioLines, Plus } from '@lucide/vue'
import type { MadeBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import AddBook from './AddBook.vue'
import CorrectedWords from './CorrectedWords.vue'
import ListenBar from './ListenBar.vue'
import MadeRow from './MadeRow.vue'
import { useListening } from './useListening'
import { useMadeBooks } from './useMadeBooks'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const { books, voices, areSilent, failed, isBusy, nameOf, change, reload } = useMadeBooks()
const { book: heard, place, sentence, isOn, failed: isMute, open, close, play, pause, step, toChapter } = useListening()

/** The book whose own page led here. */
const wanted = computed(() => (/^\d+$/.test(String(route.query.book)) ? Number(route.query.book) : null))
const isAsking = ref(false)
const isAdding = computed(() => !!voices.value?.length && (isAsking.value || wanted.value !== null))
const noVoices = computed(() => {
  if (voices.value?.length === 0) return t('bookduet.made.noVoices')
  return areSilent.value ? t('bookduet.made.silent') : ''
})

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
  if (done.value && leaving.value?.key === heard.value?.key) close()
  leaving.value = null
}

function handleAsk() {
  done.value = ''
  isAsking.value = true
}

async function handleAskingClosed() {
  isAsking.value = false
  if (route.query.book !== undefined) await router.replace({ query: { ...route.query, book: undefined } })
}

async function handleAdded(key: string, title: string) {
  await reload()
  const isReady = books.value?.some((one) => one.key === key && one.state === 'Ready')
  done.value = t(isReady ? 'bookduet.made.add.ready' : 'bookduet.made.add.done', { title })
  await handleAskingClosed()
}

/** Where the focus goes back to. */
let listenButton: HTMLElement | null = null

function handleListen(book: MadeBook, button: HTMLElement) {
  listenButton = button
  void open(book)
}

function handleListened() {
  close()
  listenButton?.focus()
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
    <PageTitleRow :title="t('bookduet.made.title')" :icon="AudioLines">
      <template #actions>
        <Button type="button" size="sm" :disabled="!voices?.length" @click="handleAsk">
          <Plus class="size-4" aria-hidden="true" />
          {{ t('bookduet.made.add.button') }}
        </Button>
      </template>
    </PageTitleRow>

    <p v-if="failed" role="alert" class="text-destructive">{{ t('bookduet.made.errors.load') }}</p>

    <p ref="doneLine" role="status" tabindex="-1" class="text-sm text-foreground empty:-mb-4">{{ done }}</p>

    <template v-if="books">
      <p class="text-muted-foreground">{{ t('bookduet.made.intro') }}</p>
      <p v-if="noVoices" class="text-foreground">{{ noVoices }}</p>
      <p v-if="books.length === 0" class="text-foreground">{{ t('bookduet.made.nothing') }}</p>
      <ul v-else class="divide-y divide-border overflow-hidden rounded-lg border border-border bg-card">
        <MadeRow
          v-for="book in books"
          :key="book.key"
          :book="book"
          :voice="nameOf(book.voice)"
          :is-busy="isBusy"
          @change="handleChange(book, $event)"
          @listen="handleListen(book, $event)"
        />
      </ul>
    </template>

    <CorrectedWords />

    <ListenBar
      v-if="heard"
      :book="heard"
      :chapter="place.chapter"
      :sentence="sentence"
      :is-on="isOn"
      :failed="isMute"
      @turn="isOn ? pause() : play()"
      @step="step"
      @chapter="toChapter"
      @close="handleListened"
    />

    <AddBook
      :open="isAdding"
      :voices="voices ?? []"
      :first="wanted"
      @added="handleAdded"
      @close="handleAskingClosed"
      @close-auto-focus="handleClosed"
    />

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
