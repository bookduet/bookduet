<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { Bestsellers } from '@bookorbit/types'
import { Select } from '@/components/ui/select'
import { useCountry } from '../discover/country'
import ListState from '../ListState.vue'
import { useAnswer } from '../useAnswer'
import { listOf } from './parts'
import { useHome } from './useHome'

/** Which bestsellers are on Home. */
const { t } = useI18n()
const { home, choose } = useHome()
const { country: here, countries } = useCountry()
const isOpen = ref(false)
/** Another country, until its lists are there and the first of them can be taken. */
const next = ref('')
const country = computed(() => next.value || (home.value?.list?.country ?? here.value))
const { answer, isLoading, failed, load } = useAnswer<Bestsellers>(() =>
  country.value ? `/api/v1/bookduet/website/bestsellers?country=${country.value}` : null,
)
const list = computed(() => listOf(answer.value, home.value?.list?.id))
const kinds = computed(() =>
  [false, true]
    .map((audio) => ({
      name: t(audio ? 'bookduet.discover.audiobooks' : 'bookduet.discover.books'),
      lists: (answer.value?.lists ?? []).filter((each) => each.audio === audio),
    }))
    .filter(({ lists }) => lists.length),
)

watch(answer, (now) => {
  const first = next.value && listOf(now)
  if (!first) return
  void choose({ country: next.value, id: first.id })
  next.value = ''
})

function handleCountry(id: string | number) {
  next.value = String(id)
}

function handleList(id: string | number) {
  void choose({ country: country.value, id: String(id) })
}
</script>

<template>
  <p class="text-sm text-muted-foreground">
    <template v-if="list && !next">{{ list.name }}. </template>
    <button
      type="button"
      class="text-primary hover:underline focus-visible:outline-2 focus-visible:outline-ring"
      :aria-expanded="isOpen"
      @click="isOpen = !isOpen"
    >
      {{ t('bookduet.home.changeList') }}
    </button>
  </p>
  <div v-if="isOpen" class="mt-2 flex flex-col gap-2">
    <Select :model-value="country" :aria-label="t('bookduet.discover.country')" @update:model-value="handleCountry">
      <option v-for="each in countries" :key="each.id" :value="each.id">{{ each.name }}</option>
    </Select>
    <Select v-if="list" :model-value="list.id" :aria-label="t('bookduet.discover.list')" @update:model-value="handleList">
      <optgroup v-for="kind in kinds" :key="kind.name" :label="kind.name">
        <option v-for="each in kind.lists" :key="each.id" :value="each.id">{{ each.name }}</option>
      </optgroup>
    </Select>
    <p v-else-if="answer" class="text-sm text-muted-foreground">{{ t('bookduet.discover.noList') }}</p>
    <div v-else class="text-sm"><ListState :failed="failed" :is-loading="isLoading" @again="load" /></div>
  </div>
</template>
