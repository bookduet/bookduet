<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { useEventListener } from '@vueuse/core'
import { FileText, Library, Loader2, Smartphone, Upload, UserRound } from '@lucide/vue'
import { Permission, type BroughtHistory, type CameHistory, type HistoryColumns, type HistoryTable } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import { usePermissions } from '@/features/auth/composables/usePermissions'
import { nameOfSource } from '../whence'
import { useAnswer } from '../useAnswer'
import { bringFile, type Brought } from './bringing'
import BringAccount from './BringAccount.vue'
import ColumnsDialog from './ColumnsDialog.vue'
import HowDialog from './HowDialog.vue'

/** Brings what the reader read elsewhere. A file may be dropped anywhere on the page. */
const { t } = useI18n()
const router = useRouter()
const { hasPermission } = usePermissions()

const FILES = ['amazon', 'goodreads', 'storygraph', 'livelib'] as const
const ACCOUNTS = ['fantlab', 'hardcover'] as const
const how = ref<(typeof FILES)[number] | null>(null)
const account = ref<(typeof ACCOUNTS)[number] | null>(null)
const mayConnect = computed(() => hasPermission(Permission.ManageAppSettings))

const { answer } = useAnswer<{ histories: BroughtHistory[] }>(() => '/api/v1/bookduet/history')
const fromPhone = computed(() => answer.value?.histories.filter(({ isFromPhone }) => isFromPhone) ?? [])
const booksFromPhone = computed(() => fromPhone.value.reduce((sum, { books }) => sum + books, 0))
const already = useTemplateRef<HTMLElement>('already')
const linkOf = ({ id }: BroughtHistory) => ({ name: 'bookduet-history', params: { id } })

const seePhone = computed(() => `${t('bookduet.history.see')}: ${t('bookduet.history.from.phone.name')}`)

const picker = ref<HTMLInputElement | null>(null)
const isOver = ref(false)
const reading = ref('')
const wrong = ref('')
/** A table that the reader has to explain. */
const asked = ref<{ file: File; table: HistoryTable } | null>(null)

function open({ histories }: { histories: number[] }) {
  const [id, ...then] = histories
  void router.push({ name: 'bookduet-history', params: { id }, query: then.length ? { next: then.join() } : {} })
}

function take(file: File, brought: Brought<CameHistory>) {
  if ('why' in brought) wrong.value = t(`bookduet.history.why.${brought.why}`)
  else if ('table' in brought.came) asked.value = { file, table: brought.came.table }
  else open(brought.came)
}

async function read(file: File, columns?: HistoryColumns) {
  if (reading.value) return
  how.value = null
  wrong.value = ''
  reading.value = file.name
  const brought = await bringFile(file, columns)
  reading.value = ''
  if ('came' in brought) asked.value = null
  take(file, brought)
}

function handleUnasked() {
  asked.value = null
  wrong.value = ''
}

function handlePicked() {
  const file = picker.value?.files?.[0]
  if (file) void read(file)
  if (picker.value) picker.value.value = ''
}

const hasFiles = (event: DragEvent) => !!event.dataTransfer?.types.includes('Files')
useEventListener(window, 'dragover', (event) => {
  if (!hasFiles(event)) return
  event.preventDefault()
  isOver.value = true
})
useEventListener(window, 'dragleave', (event) => {
  if (!event.relatedTarget) isOver.value = false
})
useEventListener(window, 'drop', (event) => {
  isOver.value = false
  const file = event.dataTransfer?.files[0]
  if (!hasFiles(event)) return
  event.preventDefault()
  if (file) void read(file)
})
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.history.title')" :icon="Upload" />
    <section
      class="flex flex-col items-center gap-2 rounded-lg border border-dashed p-6 text-center transition-colors"
      :class="isOver ? 'border-primary bg-primary/10' : 'border-muted-foreground/40'"
      aria-labelledby="bookduet-drop-here"
    >
      <component
        :is="reading ? Loader2 : Upload"
        class="size-6 text-primary"
        :class="{ 'animate-spin motion-reduce:animate-none': reading }"
        aria-hidden="true"
      />
      <h2 id="bookduet-drop-here" class="font-semibold text-foreground">{{ t('bookduet.history.drop') }}</h2>
      <p class="text-sm text-muted-foreground">{{ t('bookduet.history.which') }}</p>
      <input
        ref="picker"
        type="file"
        class="hidden"
        accept=".zip,.csv,.tsv,.txt,.json"
        :aria-label="t('bookduet.history.choose')"
        @change="handlePicked"
      />
      <Button type="button" :disabled="!!reading" @click="picker?.click()">{{ t('bookduet.history.choose') }}</Button>
      <p v-if="reading" role="status" class="text-sm text-muted-foreground">{{ t('bookduet.history.reading', { name: reading }) }}</p>
      <p v-if="wrong && !asked" role="alert" class="text-sm text-destructive">{{ wrong }}</p>
    </section>

    <ul class="grid gap-3 md:grid-cols-2">
      <li v-for="id in [...FILES, ...ACCOUNTS]" :key="id" class="flex items-center gap-4 rounded-lg border border-border bg-card p-4">
        <component :is="FILES.some((file) => file === id) ? FileText : UserRound" class="size-5 shrink-0 text-primary" aria-hidden="true" />
        <div class="min-w-0 flex-1 text-sm">
          <h2 class="font-semibold text-foreground">{{ t(`bookduet.history.from.${id}.name`) }}</h2>
          <p class="text-muted-foreground">{{ t(`bookduet.history.from.${id}.about`) }}</p>
        </div>
        <Button
          v-if="id === 'fantlab' || id === 'hardcover'"
          type="button"
          variant="secondary"
          size="sm"
          :aria-label="`${t(`bookduet.history.from.${id}.do`)}: ${t(`bookduet.history.from.${id}.name`)}`"
          @click="account = id"
        >
          {{ t(`bookduet.history.from.${id}.do`) }}
        </Button>
        <Button
          v-else
          type="button"
          variant="secondary"
          size="sm"
          :aria-label="t('bookduet.history.howOf', { name: t(`bookduet.history.from.${id}.name`) })"
          @click="how = id"
        >
          {{ t('bookduet.history.how') }}
        </Button>
      </li>
      <li v-if="mayConnect" class="flex items-center gap-4 rounded-lg border border-border bg-card p-4">
        <Library class="size-5 shrink-0 text-primary" aria-hidden="true" />
        <div class="min-w-0 flex-1 text-sm">
          <h2 class="font-semibold text-foreground">{{ t('bookduet.history.from.server.name') }}</h2>
          <p class="text-muted-foreground">{{ t('bookduet.history.from.server.about') }}</p>
        </div>
        <Button as-child variant="secondary" size="sm">
          <RouterLink :to="{ name: 'settings-maintenance' }">{{ t('bookduet.history.connect') }}</RouterLink>
        </Button>
      </li>
      <li v-if="fromPhone.length" class="flex items-center gap-4 rounded-lg border border-border bg-card p-4">
        <Smartphone class="size-5 shrink-0 text-primary" aria-hidden="true" />
        <div class="min-w-0 flex-1 text-sm">
          <h2 class="font-semibold text-foreground">{{ t('bookduet.history.from.phone.name') }}</h2>
          <p class="text-muted-foreground">{{ t('bookduet.history.from.phone.about', { books: booksFromPhone }) }}</p>
        </div>
        <Button v-if="fromPhone.length === 1" as-child variant="secondary" size="sm">
          <RouterLink :to="linkOf(fromPhone[0]!)" :aria-label="seePhone">{{ t('bookduet.history.see') }}</RouterLink>
        </Button>
        <Button v-else type="button" variant="secondary" size="sm" :aria-label="seePhone" @click="already?.focus()">
          {{ t('bookduet.history.see') }}
        </Button>
      </li>
    </ul>

    <section v-if="answer?.histories.length" class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-here-already">
      <h2 id="bookduet-here-already" ref="already" tabindex="-1" class="mb-2 font-semibold text-foreground">{{ t('bookduet.history.already') }}</h2>
      <ul class="divide-y divide-border text-sm">
        <li v-for="history in answer.histories" :key="history.id" class="flex items-center gap-4 py-2">
          <div class="min-w-0 flex-1">
            <p class="font-semibold text-foreground">{{ nameOfSource(history.format) }}</p>
            <p class="break-words text-muted-foreground">
              {{ [history.name, t('bookduet.history.counting', { books: history.books, count: history.counting })].filter(Boolean).join('. ') }}
            </p>
          </div>
          <Button as-child variant="secondary" size="sm">
            <RouterLink :to="linkOf(history)">{{ t(history.isDone ? 'bookduet.history.see' : 'bookduet.history.goOn') }}</RouterLink>
          </Button>
        </li>
      </ul>
    </section>
    <p class="text-sm text-muted-foreground">{{ t('bookduet.history.private') }}</p>

    <HowDialog :of="how" @close="how = null" @choose="picker?.click()" />
    <BringAccount :site="account" @close="account = null" @came="open" />
    <ColumnsDialog
      :table="asked?.table ?? null"
      :name="asked?.file.name ?? ''"
      :busy="!!reading"
      :wrong="wrong"
      @close="handleUnasked"
      @right="asked && read(asked.file, $event)"
    />
  </div>
</template>
