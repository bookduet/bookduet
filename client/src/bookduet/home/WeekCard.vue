<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Pencil } from '@lucide/vue'
import type { HomePart, WeekAndGoal } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { formatDate } from '@/i18n/formatters'
import { longTimeOf, noonOf, zoneHere } from '../times'
import { useAnswer } from '../useAnswer'
import { isService, nameOfSource } from '../whence'
import GoalDialog from './GoalDialog.vue'
import HomeCard from './HomeCard.vue'
import { nameOf } from './parts'

/** The time of the last seven days, and how far the reader is with the books of the year. */
defineProps<{ part: HomePart }>()
const { t } = useI18n()
const { answer: week, failed, load } = useAnswer<WeekAndGoal>(() => `/api/v1/bookduet/reading/week?zone=${encodeURIComponent(zoneHere())}`)
const isChanging = ref(false)

const compared = computed(() => {
  const more = week.value!.minutes - week.value!.before
  if (more === 0) return t('bookduet.home.same')
  return t(more > 0 ? 'bookduet.home.more' : 'bookduet.home.less', { time: longTimeOf(Math.abs(more)) })
})
const most = computed(() => Math.max(1, ...week.value!.days.map(({ minutes }) => minutes)))
const dayOf = ({ on, minutes }: WeekAndGoal['days'][number]) => `${formatDate(noonOf(on), { weekday: 'long' })}: ${longTimeOf(minutes)}`
const finished = computed(() => {
  const { finished: count, goal } = week.value!
  return goal ? t('bookduet.home.ofGoal', { finished: count, goal }) : t('bookduet.home.books', { count })
})
const whence = computed(() => {
  const { year: number, brought } = week.value!
  const [year, count] = [String(number), brought.reduce((sum, { books }) => sum + books, 0)]
  if (count === 0) return t('bookduet.home.inYear', { year })
  const [{ source } = { source: '' }, ...others] = brought
  if (others.length || !isService(source)) return t('bookduet.home.inYearWithAll', { year, count })
  return t('bookduet.home.inYearWith', { year, count, source: nameOfSource(source) })
})

async function handleChanged() {
  isChanging.value = false
  await load()
}
</script>

<template>
  <HomeCard :part="part" :title="nameOf(part)" :is-loading="!week" :failed="failed" @again="load">
    <template #side>
      <RouterLink
        :to="{ name: 'bookduet-reading' }"
        class="rounded-xs text-primary hover:underline focus-visible:outline-2 focus-visible:outline-ring"
      >
        {{ t('bookduet.reading.title') }}
      </RouterLink>
    </template>
    <template v-if="week">
      <p class="text-2xl font-bold text-foreground">{{ longTimeOf(week.minutes) }}</p>
      <p v-if="week.minutes || week.before" class="text-sm text-muted-foreground">{{ compared }}</p>
      <ol class="my-3 flex h-10 items-end gap-1.5">
        <li v-for="day in week.days" :key="day.on" class="flex h-full flex-1 items-end" :title="dayOf(day)">
          <span class="sr-only">{{ dayOf(day) }}</span>
          <span
            class="w-full rounded-xs"
            :class="day.minutes ? 'bg-primary' : 'bg-muted'"
            :style="{ height: `${Math.max(6, (day.minutes / most) * 100)}%` }"
            aria-hidden="true"
          />
        </li>
      </ol>
      <div class="flex items-center gap-1">
        <p class="font-semibold text-foreground">{{ finished }}</p>
        <Button v-if="week.goal" type="button" variant="ghost" size="icon-sm" :aria-label="t('bookduet.home.changeGoal')" @click="isChanging = true">
          <Pencil class="size-3.5" aria-hidden="true" />
        </Button>
      </div>
      <p class="text-sm text-muted-foreground">{{ whence }}</p>
      <span v-if="week.goal" class="mt-2 block h-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
        <span class="block h-full rounded-full bg-primary" :style="{ width: `${Math.min(100, (week.finished / week.goal) * 100)}%` }" />
      </span>
      <Button v-else type="button" variant="link" class="h-auto self-start p-0" @click="isChanging = true">{{ t('bookduet.home.setGoal') }}</Button>
      <GoalDialog :open="isChanging" :year="week.year" :goal="week.goal" @close="isChanging = false" @changed="handleChanged" />
    </template>
  </HomeCard>
</template>
