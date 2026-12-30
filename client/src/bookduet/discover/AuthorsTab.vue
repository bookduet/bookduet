<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { BestAuthors } from '@bookorbit/types'
import { useAnswer } from '../useAnswer'
import ScoreLine from './ScoreLine.vue'
import { useWish } from './useWish'
import WishBar from './WishBar.vue'

const { t } = useI18n()
const { wish, choose } = useWish({ genre: '', language: '', above: '', atLeast: '', mine: 'false' })
const { answer, isLoading, failed, load } = useAnswer<BestAuthors>(() => {
  const { genre, language, mine } = wish.value
  const said = Object.entries({ genre, languages: language, mine: mine === 'true' ? mine : '' }).filter(([, value]) => value)
  return `/api/v1/bookduet/website/authors?${new URLSearchParams(said)}`
})
</script>

<template>
  <WishBar :wish="wish" short @choose="choose" />
  <p v-if="failed" role="alert" class="text-destructive">
    {{ t('bookduet.discover.failed') }}
    <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
  </p>
  <p v-else-if="isLoading && !answer" role="status" class="text-muted-foreground">{{ t('bookduet.discover.loading') }}</p>
  <p v-else-if="answer?.authors.length === 0" role="status" class="text-muted-foreground">{{ t('bookduet.discover.noAuthors') }}</p>
  <ol v-else-if="answer" class="divide-y divide-border overflow-hidden rounded-lg border border-border bg-card" :aria-busy="isLoading">
    <li v-for="(author, at) in answer.authors" :key="author.name" class="flex items-center gap-4 px-4 py-2.5 text-sm">
      <span class="w-7 text-muted-foreground tabular-nums">{{ at + 1 }}</span>
      <RouterLink
        :to="{ name: 'bookduet-author', params: { name: author.name } }"
        class="min-w-0 flex-1 font-semibold break-words text-foreground hover:underline"
      >
        {{ author.name }}
      </RouterLink>
      <span class="text-muted-foreground max-sm:hidden">{{ t('bookduet.discover.bookCount', { count: author.books }) }}</span>
      <span class="w-24"><ScoreLine :score="author.score" :ratings="author.ratings" /></span>
    </li>
  </ol>
</template>
