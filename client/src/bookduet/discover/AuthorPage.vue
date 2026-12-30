<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { UserRound } from '@lucide/vue'
import type { ShownBook } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { useAnswer } from '../useAnswer'
import BookGrid from './BookGrid.vue'

const props = defineProps<{ name: string }>()
const { t } = useI18n()
const { answer, failed, load } = useAnswer<{ books: ShownBook[] }>(() => `/api/v1/bookduet/website/author?name=${encodeURIComponent(props.name)}`)
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="name" :icon="UserRound" />
    <p v-if="failed" role="alert" class="text-destructive">
      {{ t('bookduet.discover.failed') }}
      <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
    </p>
    <p v-else-if="!answer" role="status" class="text-muted-foreground">{{ t('bookduet.discover.loading') }}</p>
    <p v-else-if="answer.books.length === 0" role="status" class="text-muted-foreground">{{ t('bookduet.discover.none') }}</p>
    <BookGrid v-else :books="answer.books" />
  </div>
</template>
