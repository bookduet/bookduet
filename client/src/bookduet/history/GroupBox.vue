<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

/** A group of a history: its box is for all of its books, its name shows them. */
const props = defineProps<{ name: string; books: number; counting: number; isShown: boolean }>()
const emit = defineEmits<{ count: [counts: boolean]; show: [] }>()
const { t } = useI18n()
const box = useTemplateRef('box')
const isAll = computed(() => props.counting === props.books)
const amount = computed(() =>
  isAll.value || props.counting === 0
    ? t('bookduet.discover.bookCount', { count: props.books })
    : t('bookduet.history.counting', { books: props.books, count: props.counting }),
)

/** The box shows what is saved: the browser has changed it already. */
function handleChange() {
  const counts = !isAll.value
  if (box.value) Object.assign(box.value, { checked: isAll.value, indeterminate: props.counting > 0 && !isAll.value })
  emit('count', counts)
}
</script>

<template>
  <li class="flex items-start gap-2.5 rounded-md p-2" :class="{ 'bg-primary/15': isShown }">
    <input
      ref="box"
      type="checkbox"
      class="mt-0.5 size-4 shrink-0 accent-primary"
      :checked="isAll"
      :indeterminate="counting > 0 && !isAll"
      :aria-label="t('bookduet.history.countsAll', { name })"
      @change="handleChange"
    />
    <button
      type="button"
      class="min-w-0 text-start text-sm focus-visible:outline-2 focus-visible:outline-ring"
      :aria-pressed="isShown"
      @click="emit('show')"
    >
      <span class="block font-semibold break-words text-foreground">{{ name }}</span>
      <span class="block text-muted-foreground">{{ amount }}</span>
    </button>
  </li>
</template>
