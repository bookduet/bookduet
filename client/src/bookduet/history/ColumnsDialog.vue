<script setup lang="ts">
import { computed, reactive, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { HistoryColumns, HistoryTable } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import FormDialog from '../FormDialog.vue'

/** Asks what is in a table that no service makes. The server has made a guess. */
const props = defineProps<{ table: HistoryTable | null; name: string; busy: boolean; wrong: string }>()
const emit = defineEmits<{ close: []; right: [columns: HistoryColumns] }>()
const { t } = useI18n()
const id = useId()

const FIELDS = ['title', 'author', 'stars', 'finished', 'isbn'] as const
const NOTHING: HistoryColumns = { title: 0, author: null, stars: null, outOf: 5, finished: null, dayFirst: true, isbn: null }
const columns = reactive<HistoryColumns>({ ...NOTHING })
watch(
  () => props.table,
  (table) => Object.assign(columns, table?.guess ?? NOTHING),
  { immediate: true },
)

const scales = computed(() => (columns.stars === null ? [] : (props.table?.scales[columns.stars] ?? [])))
watch(scales, (now) => {
  if (now.length && !now.includes(columns.outOf)) columns.outOf = now[0]!
})
const isEither = computed(() => columns.finished !== null && !!props.table?.eitherOrder.includes(columns.finished))
const nameOf = (at: number) => props.table?.columns[at]?.trim() || t('bookduet.history.columns.nameless', { number: at + 1 })
const inFirst = (field: (typeof FIELDS)[number]) => {
  const at = columns[field]
  return at === null ? '' : (props.table?.first[at] ?? '')
}

function handleColumn(field: (typeof FIELDS)[number], value: string | number) {
  const at = value === '' ? null : Number(value)
  if (field !== 'title') columns[field] = at
  else if (at !== null) columns.title = at
}
</script>

<template>
  <FormDialog
    :open="table !== null"
    :title="t('bookduet.history.columns.heading')"
    :description="table ? t('bookduet.history.columns.rows', { name, count: table.rows }) : ''"
    :busy="busy"
    @close="emit('close')"
    @submit="emit('right', { ...columns })"
  >
    <div v-if="table" class="grid grid-cols-[auto_1fr] items-center gap-x-4 gap-y-2 text-sm">
      <template v-for="field in FIELDS" :key="field">
        <label :for="`${id}-${field}`" class="font-medium text-foreground">{{ t(`bookduet.history.columns.${field}`) }}</label>
        <div class="min-w-0">
          <Select :id="`${id}-${field}`" :model-value="columns[field] ?? ''" @update:model-value="handleColumn(field, $event)">
            <option v-if="field !== 'title'" value="">{{ t('bookduet.history.columns.unused') }}</option>
            <option v-for="(_, at) in table.columns" :key="at" :value="at">{{ nameOf(at) }}</option>
          </Select>
          <p v-if="inFirst(field)" class="mt-0.5 truncate text-xs text-muted-foreground">
            {{ t('bookduet.history.columns.first', { text: inFirst(field) }) }}
          </p>
        </div>
      </template>
      <template v-if="scales.length > 1">
        <label :for="`${id}-scale`" class="font-medium text-foreground">{{ t('bookduet.history.columns.outOf') }}</label>
        <Select :id="`${id}-scale`" :model-value="columns.outOf" @update:model-value="columns.outOf = Number($event)">
          <option v-for="scale in scales" :key="scale" :value="scale">{{ scale }}</option>
        </Select>
      </template>
      <template v-if="isEither">
        <label :for="`${id}-order`" class="font-medium text-foreground">{{ t('bookduet.history.columns.order') }}</label>
        <Select :id="`${id}-order`" :model-value="String(columns.dayFirst)" @update:model-value="columns.dayFirst = $event === 'true'">
          <option value="true">{{ t('bookduet.history.columns.dayFirst') }}</option>
          <option value="false">{{ t('bookduet.history.columns.monthFirst') }}</option>
        </Select>
      </template>
    </div>
    <p v-if="wrong" role="alert" class="text-sm text-destructive">{{ wrong }}</p>
    <template #buttons>
      <Button type="button" variant="outline" @click="emit('close')">{{ t('common.cancel') }}</Button>
      <Button type="submit" :disabled="busy">{{ t('bookduet.history.columns.right') }}</Button>
    </template>
  </FormDialog>
</template>
