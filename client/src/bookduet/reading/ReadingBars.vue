<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { ReadingBar, ReadingSpan } from '@bookorbit/types'
import { formatDate } from '@/i18n/formatters'
import { noonOf, timeOf } from '../times'
import { nameOfSource } from '../whence'

/** Books in each month or year, by where they were read. A week and a month show the time of each day instead. */
const props = defineProps<{ bars: ReadingBar[]; span: ReadingSpan }>()
const { t } = useI18n()

/** The first is for reading here. */
const COLOURS = ['bg-primary', 'bg-amber-500', 'bg-sky-500', 'bg-rose-400', 'bg-violet-400', 'bg-emerald-700', 'bg-stone-400']
const isTime = computed(() => props.span === 'week' || props.span === 'month')

const parts = computed(() => {
  if (isTime.value) {
    return (['readMinutes', 'heardMinutes'] as const).map((what) => ({
      id: what,
      name: t(`bookduet.reading.${what}`),
      of: (bar: ReadingBar) => bar[what],
    }))
  }
  const sources = [...new Set(props.bars.flatMap(({ finished }) => Object.keys(finished)))]
  return sources
    .sort((a, b) => Number(b === 'here') - Number(a === 'here') || (a < b ? -1 : 1))
    .map((id) => ({ id, name: nameOfSource(id), of: ({ finished }: ReadingBar) => finished[id] ?? 0 }))
})
const colourOf = (at: number) => COLOURS[Math.min(at, COLOURS.length - 1)]
const sumOf = (bar: ReadingBar) => parts.value.reduce((sum, { of }) => sum + of(bar), 0)
const most = computed(() => Math.max(1, ...props.bars.map(sumOf)))
const amountOf = (many: number) => (isTime.value ? timeOf(many) : t('bookduet.discover.bookCount', { count: many }))

const NAMES = {
  week: { short: { weekday: 'short' }, long: { weekday: 'long', day: 'numeric', month: 'long' } },
  month: { short: { day: 'numeric' }, long: { day: 'numeric', month: 'long' } },
  year: { short: { month: 'narrow' }, long: { month: 'long' } },
  all: { short: { year: '2-digit' }, long: { year: 'numeric' } },
} as const
const shortOf = ({ on }: ReadingBar) => formatDate(noonOf(on), NAMES[props.span].short)

function saidOf(bar: ReadingBar): string {
  const amounts = parts.value.filter(({ of }) => of(bar) > 0).map(({ name, of }) => `${name} ${amountOf(of(bar))}`)
  return `${formatDate(noonOf(bar.on), NAMES[props.span].long)}: ${amounts.length ? amounts.join(', ') : t('bookduet.reading.nothing')}`
}
const title = computed(() => t(`bookduet.reading.bars.${props.span}`))
</script>

<template>
  <section class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-bars">
    <div class="mb-4 flex flex-wrap items-baseline gap-x-4 gap-y-1">
      <h2 id="bookduet-bars" class="font-semibold text-foreground">{{ title }}</h2>
      <ul class="flex flex-wrap gap-x-4 text-sm text-muted-foreground">
        <li v-for="(part, at) in parts" :key="part.id" class="inline-flex items-center gap-1.5">
          <span class="size-2.5 rounded-xs" :class="colourOf(at)" aria-hidden="true" />{{ part.name }}
        </li>
      </ul>
    </div>
    <ol class="flex gap-[3%]" :class="{ 'gap-[1%]!': bars.length > 15 }">
      <li v-for="bar in bars" :key="bar.on" class="max-w-20 min-w-0 flex-1" :title="saidOf(bar)">
        <span class="sr-only">{{ saidOf(bar) }}</span>
        <span class="flex h-32 flex-col-reverse gap-0.5" aria-hidden="true">
          <template v-for="(part, at) in parts" :key="part.id">
            <span v-if="part.of(bar)" class="w-full rounded-xs" :class="colourOf(at)" :style="{ height: `${(part.of(bar) / most) * 100}%` }" />
          </template>
        </span>
        <span class="mt-1 block truncate text-center text-xs text-muted-foreground" :class="{ 'max-sm:hidden': bars.length > 15 }" aria-hidden="true">
          {{ shortOf(bar) }}
        </span>
      </li>
    </ol>
  </section>
</template>
