<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { BestRated, ShownBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { formatNumber } from '@/i18n/formatters'
import { api } from '@/lib/api'
import { useAnswer } from '../useAnswer'
import BookGrid from './BookGrid.vue'
import { useWish } from './useWish'
import WishBar from './WishBar.vue'

/** With [free] only what some site gives away. */
const props = defineProps<{ free?: boolean }>()
const { t } = useI18n()
const { wish, choose } = useWish({
  genre: '',
  language: '',
  above: '',
  atLeast: props.free ? '' : '100',
  mine: 'false',
})

const path = computed(() => {
  const { genre, language, above, atLeast, mine } = wish.value
  const asked = { genre, languages: language, above, atLeast, mine: mine === 'true' ? mine : '', free: props.free ? 'true' : '' }
  const said = Object.entries(asked).filter(([, value]) => value)
  return `/api/v1/bookduet/website/best?${new URLSearchParams(said)}`
})
const { answer, isLoading, failed, load } = useAnswer<BestRated>(() => path.value)

const more = shallowRef<ShownBook[]>([])
const isMoreLoading = ref(false)
const isMoreFailed = ref(false)
/** How many the server gave. The scores change meanwhile, so one may come twice. */
const read = ref(0)
const isOver = ref(false)
const books = computed(() => [...(answer.value?.books ?? []), ...more.value])

watch(path, () => {
  more.value = []
  read.value = 0
  isOver.value = false
  isMoreFailed.value = false
})

async function handleMore() {
  const of = path.value
  isMoreLoading.value = true
  const response = await api(`${of}&skip=${(answer.value?.books.length ?? 0) + read.value}`).catch(() => null)
  const next = response?.ok ? ((await response.json().catch(() => null)) as BestRated | null) : null
  isMoreLoading.value = false
  if (of !== path.value) return
  isMoreFailed.value = !next
  if (!next) return
  const there = new Set(books.value.map(({ key }) => key))
  read.value += next.books.length
  isOver.value = next.books.length === 0 || answer.value!.books.length + read.value >= next.count
  more.value = [...more.value, ...next.books.filter(({ key }) => !there.has(key))]
}
</script>

<template>
  <p v-if="free" class="text-muted-foreground">{{ t('bookduet.discover.freeIntro') }}</p>
  <WishBar :wish="wish" @choose="choose" />
  <p v-if="failed" role="alert" class="text-destructive">
    {{ t('bookduet.discover.failed') }}
    <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
  </p>
  <p v-else-if="isLoading && !answer" role="status" class="text-muted-foreground">{{ t('bookduet.discover.loading') }}</p>
  <template v-else-if="answer">
    <p role="status" class="text-sm text-muted-foreground">
      {{ answer.count === 0 ? t('bookduet.discover.none') : t('bookduet.discover.count', { count: answer.count }) }}
    </p>
    <BookGrid :books="books" :aria-busy="isLoading" />
    <p v-if="isMoreFailed" role="alert" class="text-destructive">{{ t('bookduet.discover.failed') }}</p>
    <Button
      v-if="!isOver && books.length < answer.count"
      type="button"
      variant="outline"
      class="self-center"
      :disabled="isMoreLoading"
      @click="handleMore"
    >
      {{ t('bookduet.discover.more', { shown: formatNumber(books.length), all: formatNumber(answer.count) }) }}
    </Button>
  </template>
</template>
