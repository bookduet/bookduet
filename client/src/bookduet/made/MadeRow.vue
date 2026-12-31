<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { MadeBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Headphones } from '@lucide/vue'
import { formatPercent } from '@/i18n/formatters'

const props = defineProps<{ book: MadeBook; voice: string; isBusy: boolean }>()
const emit = defineEmits<{ change: [how: 'stop' | 'go' | 'take']; listen: [button: HTMLElement] }>()
const { t } = useI18n()

const sum = (counts: number[]) => counts.reduce((all, one) => all + one, 0)
/** Rounded down: only what is ready is at 100%. */
const percent = computed(() => {
  const all = sum(props.book.chapters.map(({ sentences }) => sentences))
  return all ? Math.floor((100 * sum(props.book.chapters.map(({ made }) => made))) / all) : 0
})
/** One button for both, so that it stays under the finger, and in focus. */
const turn = computed(() => (props.book.state === 'Stopped' ? 'go' : 'stop'))
const says = computed(() => {
  const { state, chapters, atNight, isNext } = props.book
  if (state === 'Making') {
    const at = chapters.findIndex(({ made, sentences }) => made < sentences)
    return t('bookduet.made.making', { chapter: at < 0 ? chapters.length : at + 1, count: chapters.length })
  }
  if (state === 'Stopped') return t('bookduet.made.stopped', { percent: formatPercent(percent.value / 100) })
  if (state === 'Ready') return t('bookduet.made.ready')
  if (atNight) return t('bookduet.made.night')
  return t(isNext ? 'bookduet.made.next' : 'bookduet.made.waits')
})
</script>

<template>
  <li class="grid items-center gap-x-6 gap-y-2 px-4 py-4 md:px-5 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_minmax(0,1.5fr)_14rem]">
    <div class="min-w-0">
      <p class="font-medium break-words text-foreground">{{ book.title }}</p>
      <p v-if="book.author" class="text-sm break-words text-muted-foreground">{{ book.author }}</p>
    </div>
    <p class="text-sm text-foreground">{{ voice }}</p>
    <div class="min-w-0">
      <div
        v-if="book.state === 'Making' || (book.state === 'Waiting' && percent > 0)"
        role="progressbar"
        aria-valuemin="0"
        aria-valuemax="100"
        :aria-valuenow="percent"
        :aria-label="t('bookduet.made.progress', { title: book.title })"
        class="mb-1 h-1.5 max-w-48 overflow-hidden rounded-full bg-muted"
      >
        <div class="h-full rounded-full bg-primary" :style="{ width: `${percent}%` }" />
      </div>
      <p class="text-sm text-muted-foreground">{{ says }}</p>
    </div>
    <div class="flex flex-wrap gap-2 lg:justify-end">
      <Button
        v-if="book.state === 'Ready'"
        type="button"
        variant="outline"
        size="sm"
        :aria-label="t('bookduet.made.listening.one', { title: book.title })"
        @click="emit('listen', $event.currentTarget as HTMLElement)"
      >
        <Headphones class="size-4" aria-hidden="true" />
        {{ t('bookduet.made.listening.start') }}
      </Button>
      <Button v-if="book.hasWords" as-child variant="outline" size="sm">
        <RouterLink :to="{ name: 'bookduet-words', params: { key: book.key } }" :aria-label="t('bookduet.made.check.openOne', { title: book.title })">
          {{ t('bookduet.made.check.open') }}
        </RouterLink>
      </Button>
      <Button
        v-if="book.state !== 'Ready'"
        type="button"
        variant="outline"
        size="sm"
        class="aria-disabled:opacity-50"
        :aria-disabled="isBusy"
        :aria-label="t(`bookduet.made.${turn}One`, { title: book.title })"
        @click="emit('change', turn)"
      >
        {{ t(`bookduet.made.${turn}`) }}
      </Button>
      <Button
        v-if="book.state !== 'Making'"
        type="button"
        variant="outline"
        size="sm"
        class="aria-disabled:opacity-50"
        :aria-disabled="isBusy"
        :aria-label="t('bookduet.made.takeOne', { title: book.title })"
        @click="emit('change', 'take')"
      >
        {{ t('bookduet.made.take') }}
      </Button>
    </div>
  </li>
</template>
