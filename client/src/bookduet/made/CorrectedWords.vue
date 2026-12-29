<script setup lang="ts">
import { nextTick, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import type { WordCorrection } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { useCorrections } from './useCorrections'

const { t } = useI18n()
const { corrections, failed, isBusy, takeBack } = useCorrections()
const done = ref('')
const doneLine = useTemplateRef('doneLine')

const whereOf = ({ book, title }: WordCorrection) => (book ? (title ?? t('bookduet.made.words.oneBook')) : t('bookduet.made.words.allBooks'))

async function handleTakeBack({ id, word }: WordCorrection) {
  if (isBusy.value) return
  done.value = ''
  if (!(await takeBack(id))) return void toast.error(t('bookduet.made.errors.save'))
  done.value = t('bookduet.made.words.done', { word })
  // The button is gone with its word.
  await nextTick()
  doneLine.value?.focus()
}
</script>

<template>
  <section v-if="corrections.length || done || failed" class="flex flex-col gap-2" aria-labelledby="corrected-words">
    <h2 id="corrected-words" class="text-lg font-semibold text-foreground">{{ t('bookduet.made.words.title') }}</h2>
    <p class="text-sm text-muted-foreground">{{ t('bookduet.made.words.intro') }}</p>
    <p v-if="failed" role="alert" class="text-destructive">{{ t('bookduet.made.errors.words') }}</p>
    <p ref="doneLine" role="status" tabindex="-1" class="text-sm text-foreground empty:-mb-2">{{ done }}</p>
    <ul v-if="corrections.length" class="divide-y divide-border overflow-hidden rounded-lg border border-border bg-card">
      <li
        v-for="one in corrections"
        :key="one.id"
        class="grid items-center gap-x-6 gap-y-1 px-4 py-3 md:px-5 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_14rem]"
      >
        <p class="min-w-0 break-words text-foreground">
          {{ one.word }} <span aria-hidden="true" class="text-muted-foreground">→</span>
          <span class="sr-only">{{ t('bookduet.made.words.as') }}</span> <b class="font-medium">{{ one.said }}</b>
        </p>
        <p class="min-w-0 text-sm break-words text-muted-foreground">{{ whereOf(one) }}</p>
        <div class="lg:text-right">
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="aria-disabled:opacity-50"
            :aria-disabled="isBusy"
            :aria-label="t('bookduet.made.words.takeOne', { word: one.word, where: whereOf(one) })"
            @click="handleTakeBack(one)"
          >
            {{ t('bookduet.made.take') }}
          </Button>
        </div>
      </li>
    </ul>
  </section>
</template>
