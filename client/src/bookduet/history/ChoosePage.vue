<script setup lang="ts">
import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { Search, Upload } from '@lucide/vue'
import type { HistoryBook, HistoryBooks, HistoryDetails, HistoryGroup, HistoryOrder } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select } from '@/components/ui/select'
import { formatNumber } from '@/i18n/formatters'
import { api } from '@/lib/api'
import ShownCover from '../discover/ShownCover.vue'
import { useWish } from '../discover/useWish'
import ListState from '../ListState.vue'
import { dayName, timeOf } from '../times'
import { send, useAnswer } from '../useAnswer'
import { nameOfSource } from '../whence'
import GroupBox from './GroupBox.vue'

/** Which books of a history count: whole groups at the left, single books at the right. */
const props = defineProps<{ id: string }>()
const { t } = useI18n()
const route = useRoute()
const router = useRouter()

const at = computed(() => `/api/v1/bookduet/history/${props.id}`)
const { answer: history, isLoading, failed, load } = useAnswer<HistoryDetails>(() => at.value)
const { wish, choose } = useWish({ group: '', text: '', order: 'date' })
const query = computed(() => new URLSearchParams(Object.entries(wish.value).filter(([, value]) => value)).toString())
const {
  answer: page,
  isLoading: areBooksLoading,
  failed: booksFailed,
  load: loadBooks,
} = useAnswer<HistoryBooks>(() => `${at.value}/books?${query.value}`)

const ORDER: HistoryGroup[] = ['Read', 'Started', 'Children', 'Unopened']
const ORDERS: HistoryOrder[] = ['date', 'title', 'author', 'time']
const groups = computed(() => ORDER.flatMap((group) => history.value?.groups.filter((each) => each.group === group && each.books > 0) ?? []))
const nameOfGroup = (group: HistoryGroup) => t(`bookduet.history.groups.${group === 'Unopened' && !history.value?.buys ? 'Wished' : group}`)
const name = computed(() => (history.value ? nameOfSource(history.value.format) : ''))

/** What came after the first page, as long as that is the same. */
const more = shallowRef<{ of: HistoryBooks | null; books: HistoryBook[] }>({ of: null, books: [] })
const listed = computed(() => [...(page.value?.books ?? []), ...(more.value.of === page.value ? more.value.books : [])])
/** What was ticked since the list came. It isn't asked for again, so that nobody loses their place in it. */
const ticked = shallowRef(new Map<number, boolean>())
watch(page, () => (ticked.value = new Map()))
const books = computed(() => listed.value.map((book) => ({ ...book, counts: ticked.value.get(book.id) ?? book.counts })))
const isBusy = ref(false)
/** Ticks are saved in their order. */
let saved = Promise.resolve()
let unsaved = 0

let waiting: ReturnType<typeof setTimeout> | undefined
onScopeDispose(() => clearTimeout(waiting))
function handleSearch(text: string | number) {
  clearTimeout(waiting)
  waiting = setTimeout(() => choose('text', text), 300)
}

async function handleMore() {
  if (isBusy.value) return
  const of = page.value
  isBusy.value = true
  await saved
  const response = await api(`${at.value}/books?${query.value}&skip=${books.value.length}`).catch(() => null)
  const next = response?.ok ? ((await response.json().catch(() => null)) as HistoryBooks | null) : null
  isBusy.value = false
  if (of !== page.value) return
  if (!next) return void toast.error(t('bookduet.discover.failed'))
  more.value = { of, books: [...(more.value.of === of ? more.value.books : []), ...next.books] }
}

function count(which: { books?: number[]; group?: HistoryGroup }, counts: boolean) {
  const of = page.value
  const meant = listed.value.filter(({ id, group }) => which.books?.includes(id) ?? group === which.group)
  ticked.value = new Map([...ticked.value, ...meant.map(({ id }): [number, boolean] => [id, counts])])
  saved = saved.then(async () => {
    const isDone = await send(`${at.value}/counts`, 'PUT', { ...which, counts })
    if (!isDone) {
      unsaved++
      toast.error(t('bookduet.discover.notSaved'))
    }
    // Another list may have come before this was saved.
    const isOld = !isDone || page.value !== of || areBooksLoading.value
    await Promise.all([load(), ...(isOld ? [loadBooks()] : [])])
  })
}

async function handleUse() {
  isBusy.value = true
  const before = unsaved
  await saved
  if (unsaved !== before) return void (isBusy.value = false)
  const isDone = await send(`${at.value}/use`, 'POST', {})
  isBusy.value = false
  if (!isDone) return void toast.error(t('bookduet.discover.notSaved'))
  const { next: then } = route.query
  void router.push({ name: 'bookduet-history-done', params: { id: props.id }, query: then ? { next: then } : {} })
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="history ? t('bookduet.history.booksFrom', { count: history.books, name }) : t('bookduet.history.title')" :icon="Upload">
      <template v-if="history" #actions>
        <Button type="button" :disabled="isBusy" @click="handleUse">{{ t('bookduet.history.use', { count: history.counting }) }}</Button>
      </template>
    </PageTitleRow>
    <p v-if="failed === 'missing'" role="alert" class="text-destructive">{{ t('bookduet.history.gone') }}</p>
    <ListState v-else-if="!history" :failed="failed" :is-loading="isLoading" @again="load" />
    <template v-else>
      <div class="grid items-start gap-4 lg:grid-cols-[13rem_1fr]">
        <section class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-groups">
          <h2 id="bookduet-groups" class="mb-3 font-semibold text-foreground">{{ t('bookduet.history.groups.title') }}</h2>
          <ul class="flex flex-col gap-1">
            <GroupBox
              v-for="each in groups"
              :key="each.group"
              :name="nameOfGroup(each.group)"
              :books="each.books"
              :counting="each.counting"
              :is-shown="wish.group === each.group"
              @count="count({ group: each.group }, $event)"
              @show="choose('group', wish.group === each.group ? '' : each.group)"
            />
          </ul>
          <p class="mt-3 text-sm text-muted-foreground">{{ t('bookduet.history.unticked') }}</p>
        </section>
        <section class="min-w-0 rounded-lg border border-border bg-card p-4" :aria-label="t('bookduet.discover.books')">
          <div class="mb-2 flex flex-wrap items-center gap-2">
            <div class="relative w-56 max-w-full">
              <Search class="pointer-events-none absolute start-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
              <Input
                :model-value="wish.text"
                type="search"
                class="ps-9"
                maxlength="200"
                :aria-label="t('bookduet.find.inList')"
                :placeholder="t('bookduet.find.inList')"
                @update:model-value="handleSearch"
              />
            </div>
            <Select
              :model-value="wish.order"
              :aria-label="t('bookduet.history.order')"
              class="ms-auto w-auto"
              @update:model-value="choose('order', $event)"
            >
              <option v-for="order in ORDERS" :key="order" :value="order">{{ t(`bookduet.history.orders.${order}`) }}</option>
            </Select>
          </div>
          <ListState v-if="!page" :failed="booksFailed" :is-loading="areBooksLoading" @again="loadBooks" />
          <p v-else-if="page.count === 0" role="status" class="text-muted-foreground">{{ t('bookduet.discover.none') }}</p>
          <table v-else class="w-full text-sm" :aria-busy="areBooksLoading">
            <thead class="border-b border-border text-start text-xs text-muted-foreground">
              <tr>
                <th class="w-8 py-2">
                  <span class="sr-only">{{ t('bookduet.history.counts') }}</span>
                </th>
                <th class="w-12">
                  <span class="sr-only">{{ t('bookduet.discover.cover') }}</span>
                </th>
                <th class="px-2 text-start font-normal">{{ wish.group ? nameOfGroup(wish.group as HistoryGroup) : t('bookduet.discover.book') }}</th>
                <th class="w-24 text-start font-normal max-sm:hidden">{{ t('bookduet.history.time') }}</th>
                <th class="w-40 text-start font-normal max-sm:hidden">{{ t('bookduet.history.finished') }}</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-border">
              <tr v-for="book in books" :key="book.id">
                <td>
                  <input
                    type="checkbox"
                    class="size-4 accent-primary"
                    :checked="book.counts"
                    :aria-label="t('bookduet.history.countsOne', { title: book.title })"
                    @change="count({ books: [book.id] }, !book.counts)"
                  />
                </td>
                <td class="py-1.5"><ShownCover :book="book" plain class="w-8!" /></td>
                <td class="px-2">
                  <span class="font-semibold break-words text-foreground">{{ book.title }}</span>
                  <span class="block break-words text-muted-foreground">{{ book.author }}</span>
                </td>
                <td class="text-muted-foreground max-sm:hidden">{{ book.minutes ? timeOf(book.minutes) : '' }}</td>
                <td class="text-muted-foreground max-sm:hidden">
                  {{ book.finishedOn ? dayName(book.finishedOn) : book.isFinished ? t('bookduet.reading.noDay') : '' }}
                </td>
              </tr>
            </tbody>
          </table>
          <Button
            v-if="page && books.length < page.count"
            type="button"
            variant="outline"
            class="mx-auto mt-3 flex"
            :aria-busy="isBusy"
            @click="handleMore"
          >
            {{ t('bookduet.discover.more', { shown: formatNumber(books.length), all: formatNumber(page.count) }) }}
          </Button>
        </section>
      </div>
    </template>
  </div>
</template>
