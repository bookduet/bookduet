<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { toast } from 'vue-sonner'
import { AudioLines, Volume2 } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import ListState from '../ListState.vue'
import { useMadeBooks } from './useMadeBooks'
import { useWordsToCheck, type WordToCheck } from './useWordsToCheck'

/** So many are shown at first, and with each press. */
const PART = 50

const { t } = useI18n()
const route = useRoute()
const { books, failed: noBooks, reload } = useMadeBooks()
const book = computed(() => books.value?.find(({ key }) => key === route.params.key))
const { answer, isLoading, failed, load, saidOf, settle, isMute } = useWordsToCheck(() => book.value)
const shown = ref(PART)
const words = computed(() => answer.value?.words.slice(0, shown.value) ?? [])
const isBusy = ref(false)

const nameOf = ({ chapter, sentence, at }: WordToCheck) => `${chapter}-${sentence}-${at}`

async function handleSettle(word: WordToCheck, said: string) {
  if (isBusy.value) return
  isBusy.value = true
  if (!(await settle(word, said))) toast.error(t('bookduet.made.errors.save'))
  isBusy.value = false
}

async function handleAgain() {
  if (book.value) await load()
  else noBooks.value = !(await reload())
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-4xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.made.check.title')" :icon="AudioLines">
      <template #eyebrow>
        <RouterLink :to="{ name: 'bookduet-made' }" class="text-sm text-muted-foreground underline">{{ t('bookduet.made.title') }}</RouterLink>
      </template>
    </PageTitleRow>

    <h2 v-if="book" class="text-lg font-semibold break-words text-foreground">{{ book.title }}</h2>
    <p v-else-if="books" class="text-foreground">{{ t('bookduet.made.check.gone') }}</p>
    <ListState :failed="failed || (!books && noBooks)" :is-loading="isLoading || !books" @again="handleAgain" />

    <template v-if="answer">
      <p class="text-muted-foreground">
        {{ t('bookduet.made.check.settled', { count: answer.settled }) }}
        {{ answer.words.length ? t('bookduet.made.check.intro') : t('bookduet.made.check.nothing') }}
      </p>
      <p v-if="isMute" role="alert" class="text-destructive">{{ t('bookduet.made.listening.failed') }}</p>
      <ul v-if="words.length" class="divide-y divide-border overflow-hidden rounded-lg border border-border bg-card">
        <li v-for="word in words" :key="nameOf(word)" class="grid items-center gap-x-6 gap-y-2 px-4 py-3 md:px-5 lg:grid-cols-[minmax(0,1fr)_auto]">
          <p :id="`word-${nameOf(word)}`" class="min-w-0 break-words text-foreground">
            {{ word.text.slice(0, word.at) }}<b class="font-semibold text-primary">{{ word.word }}</b
            >{{ word.text.slice(word.at + word.word.length) }}
          </p>
          <div role="group" :aria-labelledby="`word-${nameOf(word)}`" class="flex flex-wrap gap-2">
            <Button
              v-for="reading in word.readings"
              :key="reading"
              type="button"
              size="sm"
              :variant="saidOf(word) === reading ? 'default' : 'outline'"
              class="aria-disabled:opacity-50"
              :aria-disabled="isBusy"
              :aria-pressed="saidOf(word) === reading"
              @click="handleSettle(word, reading)"
            >
              <Volume2 class="size-4" aria-hidden="true" />
              {{ reading }}
            </Button>
          </div>
        </li>
      </ul>
      <Button v-if="answer.words.length > shown" type="button" variant="outline" class="self-start" @click="shown += PART">
        {{ t('bookduet.made.check.more', { count: answer.words.length - shown }) }}
      </Button>
    </template>
  </div>
</template>
