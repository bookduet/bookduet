<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ExternalLink } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import FormDialog from '../FormDialog.vue'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'

/** How one gets one's own file out of a service. */
const props = defineProps<{ of: 'amazon' | 'goodreads' | 'storygraph' | 'livelib' | null }>()
const emit = defineEmits<{ close: []; choose: [] }>()
const { t } = useI18n()
const { choice, ask } = useWebsiteChoice()
onMounted(ask)

const AMAZONS: Record<string, string> = {
  US: 'amazon.com',
  GB: 'amazon.co.uk',
  DE: 'amazon.de',
  FR: 'amazon.fr',
  ES: 'amazon.es',
  IT: 'amazon.it',
  NL: 'amazon.nl',
  PL: 'amazon.pl',
  CA: 'amazon.ca',
  AU: 'amazon.com.au',
  JP: 'amazon.co.jp',
  IN: 'amazon.in',
  BR: 'amazon.com.br',
  MX: 'amazon.com.mx',
}
const STEPS = { amazon: 4, goodreads: 3, storygraph: 3, livelib: 2 }
const PAGES = { goodreads: 'https://www.goodreads.com/review/import', storygraph: 'https://app.thestorygraph.com/user-export', livelib: null }

const chosen = ref('')
const amazon = computed(() => chosen.value || AMAZONS[choice.value?.country ?? ''] || AMAZONS.US)
const page = computed(() => {
  if (!props.of) return null
  return props.of === 'amazon' ? `https://www.${amazon.value}/hz/privacy-central/data-requests/preview.html` : PAGES[props.of]
})
</script>

<template>
  <FormDialog
    :open="of !== null"
    :title="of ? t(`bookduet.history.from.${of}.name`) : ''"
    :description="of ? t(`bookduet.history.from.${of}.first`) : ''"
    @close="emit('close')"
    @submit="emit('choose')"
  >
    <template v-if="of">
      <ol class="list-decimal space-y-2 ps-5 text-sm text-foreground marker:text-muted-foreground">
        <li v-for="step in STEPS[of]" :key="step">{{ t(`bookduet.history.from.${of}.step${step}`) }}</li>
      </ol>
      <label v-if="of === 'amazon'" class="flex items-center gap-3 text-sm font-medium text-foreground">
        {{ t('bookduet.history.yourAmazon') }}
        <Select :model-value="amazon" class="w-auto" @update:model-value="chosen = String($event)">
          <option v-for="site in AMAZONS" :key="site" :value="site">{{ site }}</option>
        </Select>
      </label>
    </template>
    <template #buttons>
      <Button type="submit" variant="outline">{{ t('bookduet.history.haveFile') }}</Button>
      <Button v-if="page" as-child>
        <a :href="page" target="_blank" rel="noopener noreferrer">
          {{ t('bookduet.history.openPage') }}<ExternalLink class="size-4" aria-hidden="true" />
        </a>
      </Button>
    </template>
  </FormDialog>
</template>
