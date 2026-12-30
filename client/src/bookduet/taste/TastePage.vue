<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { SlidersHorizontal, Upload } from '@lucide/vue'
import type { MyTaste, TasteChange } from '@bookorbit/types'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import { formatConjunctionList } from '@/i18n/formatters'
import { useGenres } from '../discover/useGenres'
import ListState from '../ListState.vue'
import { send, useAnswer } from '../useAnswer'
import { nameOfSource } from '../whence'
import LikingChips from './LikingChips.vue'

/** What suggestions are made of. Everything is saved as soon as it is said. */
const { t } = useI18n()
const id = useId()
const { genres } = useGenres()
const { answer: taste, isLoading, failed, load } = useAnswer<MyTaste>(() => '/api/v1/bookduet/taste')

const POPULAR = [0, 1, 2, 3] as const
const isBusy = ref(false)
const isChanging = ref(false)
const words = ref('')
const isSaved = ref(false)
watch(taste, (now, before) => {
  // What is being written isn't taken away by an answer.
  if (now && (!before || words.value === before.words)) words.value = now.words
})

const brought = computed(() => {
  const { histories = [] } = taste.value ?? {}
  if (!histories.length) return t('bookduet.taste.noHistory')
  const sum = (what: 'books' | 'counting') => histories.reduce((all, each) => all + each[what], 0)
  const from = formatConjunctionList([...new Set(histories.map(({ format }) => nameOfSource(format)))])
  return t('bookduet.taste.history', { books: sum('books'), from, count: sum('counting') })
})

async function change(what: TasteChange): Promise<void> {
  isBusy.value = true
  await save(what)
  isBusy.value = false
}

async function save(what: TasteChange): Promise<void> {
  if (await send('/api/v1/bookduet/taste', 'PUT', what)) await load()
  else toast.error(t('bookduet.discover.notSaved'))
}

async function handleWords() {
  if (!taste.value || words.value.trim() === taste.value.words) return
  // They are saved as the reader leaves them, and that may be to press something else.
  await save({ words: words.value.trim() })
  isSaved.value = taste.value?.words === words.value.trim()
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.taste.title')" :icon="SlidersHorizontal" />
    <ListState v-if="!taste" :failed="failed" :is-loading="isLoading" @again="load" />
    <template v-else>
      <div class="grid items-start gap-4 lg:grid-cols-2">
        <section class="relative flex flex-col gap-5 rounded-lg border border-border bg-card p-4" :aria-label="t('bookduet.taste.likes')">
          <button
            v-if="taste.likes.length || taste.never.length"
            type="button"
            class="absolute end-4 top-4 text-sm text-primary hover:underline focus-visible:outline-2 focus-visible:outline-ring"
            :aria-pressed="isChanging"
            @click="isChanging = !isChanging"
          >
            {{ t(isChanging ? 'bookduet.taste.ready' : 'bookduet.taste.change') }}
          </button>
          <LikingChips
            :title="t('bookduet.taste.likes')"
            :all="taste.likes"
            :genres="genres"
            :busy="isBusy"
            :removable="isChanging"
            @change="change({ likes: $event })"
          />
          <LikingChips
            :title="t('bookduet.taste.never')"
            :all="taste.never"
            :genres="genres"
            :busy="isBusy"
            :removable="isChanging"
            @change="change({ never: $event })"
          />
        </section>
        <section class="flex flex-col gap-4 rounded-lg border border-border bg-card p-4" :aria-labelledby="`${id}-words`">
          <h2 :id="`${id}-words`" class="font-semibold text-foreground">{{ t('bookduet.taste.words') }}</h2>
          <div>
            <Textarea
              v-model="words"
              :aria-labelledby="`${id}-words`"
              :aria-describedby="`${id}-saved`"
              :placeholder="t('bookduet.taste.wordsHint')"
              maxlength="5000"
              @update:model-value="isSaved = false"
              @blur="handleWords"
            />
            <p :id="`${id}-saved`" role="status" class="mt-1 text-xs text-muted-foreground empty:hidden">
              {{ isSaved ? t('bookduet.taste.saved') : '' }}
            </p>
          </div>
          <div class="flex items-center justify-between gap-4">
            <label :for="`${id}-popular`" class="text-sm text-foreground">{{ t('bookduet.taste.popular') }}</label>
            <Select
              :id="`${id}-popular`"
              :model-value="taste.popular"
              class="w-auto"
              :disabled="isBusy"
              @update:model-value="change({ popular: Number($event) })"
            >
              <option v-for="much in POPULAR" :key="much" :value="much">{{ t(`bookduet.taste.much.${much}`) }}</option>
            </Select>
          </div>
        </section>
      </div>
      <section class="flex flex-col gap-4 rounded-lg border border-border bg-card p-4 text-sm" :aria-label="t('bookduet.taste.books')">
        <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
          <div class="min-w-0 flex-1 basis-60">
            <h2 class="font-semibold text-foreground">{{ t('bookduet.taste.myHistory') }}</h2>
            <p class="text-muted-foreground">{{ brought }}</p>
          </div>
          <Button as-child>
            <RouterLink :to="{ name: 'bookduet-bring' }">
              <Upload class="size-4" aria-hidden="true" />{{ t(taste.histories.length ? 'bookduet.taste.bringMore' : 'bookduet.history.title') }}
            </RouterLink>
          </Button>
        </div>
        <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
          <div class="min-w-0 flex-1 basis-60">
            <h2 class="font-semibold text-foreground">{{ t('bookduet.taste.notMine') }}</h2>
            <p class="text-muted-foreground">{{ t('bookduet.taste.keptOut', { count: taste.keptOut }) }}</p>
          </div>
          <Button as-child variant="secondary">
            <RouterLink :to="{ name: 'bookduet-kept-out' }">{{ t('bookduet.taste.seeThem') }}</RouterLink>
          </Button>
        </div>
      </section>
    </template>
  </div>
</template>
