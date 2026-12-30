<script setup lang="ts">
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useDashboardWidgets } from '@/features/dashboard/composables/useDashboardWidgets'
import FormDialog from '../FormDialog.vue'

/** The goal is BookOrbit's, which its own apps know too. */
const props = defineProps<{ open: boolean; year: number; goal?: number }>()
const emit = defineEmits<{ close: []; changed: [] }>()
const { t } = useI18n()
const { saveReadingGoal } = useDashboardWidgets()
/** As BookOrbit has them. */
const [USUAL, MOST] = [12, 999]
const books = ref<string | number>(USUAL)
const isBusy = ref(false)

watch(
  () => props.open,
  (open) => {
    if (open) books.value = props.goal ?? USUAL
  },
  { immediate: true },
)

async function handleSave() {
  if (isBusy.value) return
  isBusy.value = true
  try {
    await saveReadingGoal(Number(books.value))
    emit('changed')
  } catch {
    toast.error(t('bookduet.discover.notSaved'))
  } finally {
    isBusy.value = false
  }
}
</script>

<template>
  <FormDialog
    :open="open"
    :title="t(props.goal ? 'bookduet.home.changeGoal' : 'bookduet.home.setGoal')"
    :busy="isBusy"
    @close="emit('close')"
    @submit="handleSave"
  >
    <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">
      {{ t('bookduet.home.goalOf', { year: String(year) }) }}
      <Input v-model="books" type="number" inputmode="numeric" min="1" :max="MOST" step="1" required class="w-32" />
    </label>
    <template #buttons>
      <Button type="button" variant="ghost" @click="emit('close')">{{ t('bookduet.home.cancel') }}</Button>
      <Button type="submit" :disabled="isBusy">{{ t('bookduet.home.save') }}</Button>
    </template>
  </FormDialog>
</template>
