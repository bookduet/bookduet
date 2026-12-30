<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { CircleCheck } from '@lucide/vue'
import type { HistoryOutcome, ShownBook, UnsureBook } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { formatNumber } from '@/i18n/formatters'
import { api } from '@/lib/api'
import ShownCover from '../discover/ShownCover.vue'
import FindBook from '../FindBook.vue'
import FormDialog from '../FormDialog.vue'
import ListState from '../ListState.vue'
import NumberCard from '../reading/NumberCard.vue'
import { send, useAnswer } from '../useAnswer'
import { nameOfSource } from '../whence'

/** What became of a history, and the books nobody was sure about. */
const props = defineProps<{ id: string }>()
const { t } = useI18n()
const route = useRoute()
const router = useRouter()

const at = computed(() => `/api/v1/bookduet/history/${props.id}`)
const { answer: outcome, isLoading, failed, load } = useAnswer<HistoryOutcome>(() => `${at.value}/outcome`)
const { answer: unsure, load: loadUnsure } = useAnswer<{ books: UnsureBook[] }>(() => `${at.value}/unsure`)

const numbers = computed(() => {
  if (!outcome.value) return []
  const { finished, hours, since, found, unknown } = outcome.value
  const when = since ? t('bookduet.history.done.since', { hours: formatNumber(hours), year: since }) : ''
  const ended = t('bookduet.history.done.finished', { count: finished })
  return [
    { id: 'finished', number: finished, about: [ended, hours > 0 ? when : ''].filter(Boolean).join(', ') },
    { id: 'found', number: found, about: t('bookduet.history.done.found') },
    { id: 'unknown', number: unknown, about: t('bookduet.history.done.unknown') },
  ]
})
/** Other histories that were in the same file. */
const then = computed(() => (typeof route.query.then === 'string' ? route.query.then.split(',').filter(Boolean) : []))
const next = computed(() => {
  const [id, ...rest] = then.value
  return id ? { name: 'bookduet-history', params: { id }, query: rest.length ? { then: rest.join() } : {} } : null
})

const isBusy = ref(false)
const other = ref<UnsureBook | null>(null)
const chosen = ref<Pick<ShownBook, 'key' | 'title' | 'author'> | null>(null)
const isUndoing = ref(false)

async function settle({ id }: UnsureBook, key: string | null) {
  isBusy.value = true
  const isDone = await send(`${at.value}/books/${id}/work`, 'PUT', { key })
  if (isDone) await Promise.all([load(), loadUnsure()])
  else toast.error(t('bookduet.discover.notSaved'))
  isBusy.value = false
  if (isDone) other.value = null
}

function handleAnother(book: UnsureBook) {
  chosen.value = null
  other.value = book
}

function handleChosen() {
  if (other.value && chosen.value) void settle(other.value, chosen.value.key)
}

async function handleUndo() {
  isBusy.value = true
  const response = await api(at.value, { method: 'DELETE' }).catch(() => null)
  isBusy.value = false
  if (!response?.ok) return void toast.error(t('bookduet.discover.notSaved'))
  isUndoing.value = false
  toast.success(t('bookduet.history.done.undone'))
  void router.push({ name: 'bookduet-bring' })
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.history.done.title')" :icon="CircleCheck" />
    <p v-if="failed === 'missing'" role="alert" class="text-destructive">{{ t('bookduet.history.gone') }}</p>
    <ListState v-else-if="!outcome" :failed="failed" :is-loading="isLoading" @again="load" />
    <template v-else>
      <ul class="grid gap-3 sm:grid-cols-3">
        <NumberCard v-for="each in numbers" :key="each.id" :number="formatNumber(each.number)" :about="each.about" />
      </ul>
      <section v-if="unsure?.books.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-unsure">
        <h2 id="bookduet-unsure" class="font-semibold text-foreground">
          {{ t('bookduet.history.done.check', { count: outcome.unsure }) }}
          <span class="ms-2 text-sm font-normal text-muted-foreground">{{ t('bookduet.history.done.unsure') }}</span>
        </h2>
        <div class="mt-2 grid gap-x-4 border-b border-border py-2 text-xs text-muted-foreground max-md:hidden md:grid-cols-[1fr_2.5rem_1fr_16rem]">
          <span>{{ t('bookduet.history.done.fromFile') }}</span>
          <span class="col-start-3">{{ t('bookduet.history.done.thisOne') }}</span>
        </div>
        <ul class="divide-y divide-border text-sm">
          <li v-for="book in unsure.books" :key="book.id" class="grid items-center gap-x-4 gap-y-2 py-2 md:grid-cols-[1fr_2.5rem_1fr_16rem]">
            <div class="min-w-0">
              <span class="block text-xs text-muted-foreground md:hidden">{{ t('bookduet.history.done.fromFile') }}</span>
              <span class="block font-semibold break-words text-foreground">{{ book.title }}</span>
              <span class="block break-words text-muted-foreground">{{ book.author }}</span>
            </div>
            <ShownCover :book="book.maybe" plain class="w-9!" />
            <div class="min-w-0">
              <span class="block text-xs text-muted-foreground md:hidden">{{ t('bookduet.history.done.thisOne') }}</span>
              <span class="block font-semibold break-words text-foreground">{{ book.maybe.title }}</span>
              <span class="block break-words text-muted-foreground">
                {{ [book.maybe.author, book.maybe.bookId ? t('bookduet.discover.state.yours') : ''].filter(Boolean).join('. ') }}
              </span>
            </div>
            <div class="flex flex-wrap gap-1.5">
              <Button
                type="button"
                size="sm"
                :disabled="isBusy"
                :aria-label="t('bookduet.history.done.yesTo', { title: book.title })"
                @click="settle(book, book.maybe.key)"
              >
                {{ t('bookduet.history.done.yes') }}
              </Button>
              <Button
                type="button"
                size="sm"
                variant="secondary"
                :disabled="isBusy"
                :aria-label="t('bookduet.history.done.anotherFor', { title: book.title })"
                @click="handleAnother(book)"
              >
                {{ t('bookduet.history.done.another') }}
              </Button>
              <Button
                type="button"
                size="sm"
                variant="secondary"
                :disabled="isBusy"
                :aria-label="t('bookduet.history.done.leaveOne', { title: book.title })"
                @click="settle(book, null)"
              >
                {{ t('bookduet.history.done.leave') }}
              </Button>
            </div>
          </li>
        </ul>
      </section>
      <div class="flex flex-wrap gap-2">
        <Button v-if="next" as-child>
          <RouterLink :to="next">{{ t('bookduet.history.done.next') }}</RouterLink>
        </Button>
        <Button as-child :variant="next ? 'secondary' : 'default'">
          <RouterLink :to="{ name: 'bookduet-for-you' }">{{ t('bookduet.history.done.suggestions') }}</RouterLink>
        </Button>
        <Button as-child variant="secondary">
          <RouterLink :to="{ name: 'bookduet-reading' }">{{ t('bookduet.history.done.reading') }}</RouterLink>
        </Button>
        <Button type="button" variant="secondary" @click="isUndoing = true">{{ t('bookduet.history.done.undo') }}</Button>
      </div>
      <FormDialog
        :open="other !== null"
        :title="t('bookduet.reading.whichBook')"
        :description="other ? [other.title, other.author].filter(Boolean).join(', ') : ''"
        :busy="isBusy"
        @close="other = null"
        @submit="handleChosen"
      >
        <FindBook v-model="chosen" :typed="other?.title" />
        <template #buttons>
          <Button type="button" variant="outline" @click="other = null">{{ t('common.cancel') }}</Button>
          <Button type="submit" :disabled="!chosen || isBusy">{{ t('common.save') }}</Button>
        </template>
      </FormDialog>
      <ConfirmDialog
        :open="isUndoing"
        :title="t('bookduet.history.done.undoSure')"
        :description="t('bookduet.history.done.undoHint', { count: outcome.books, name: nameOfSource(outcome.format) })"
        :confirm-label="t('bookduet.history.done.undoIt')"
        :busy="isBusy"
        @confirm="handleUndo"
        @cancel="isUndoing = false"
      />
    </template>
  </div>
</template>
