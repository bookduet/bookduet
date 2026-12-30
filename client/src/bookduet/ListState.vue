<script setup lang="ts">
import { useI18n } from 'vue-i18n'

/** What to say while there is no answer, or none that helps. */
defineProps<{ failed: unknown; isLoading: boolean }>()
const emit = defineEmits<{ again: [] }>()
const { t } = useI18n()
</script>

<template>
  <p v-if="failed" role="alert" class="text-destructive">
    {{ t('bookduet.discover.failed') }}
    <button type="button" class="underline" @click="emit('again')">{{ t('bookduet.discover.again') }}</button>
  </p>
  <p v-else-if="isLoading" role="status" class="text-muted-foreground">{{ t('bookduet.discover.loading') }}</p>
</template>
