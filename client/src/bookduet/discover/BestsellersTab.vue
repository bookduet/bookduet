<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { useLocalStorage } from '@vueuse/core'
import type { Bestsellers } from '@bookorbit/types'
import { Select } from '@/components/ui/select'
import { formatDateTime } from '@/i18n/formatters'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'
import { useAnswer } from '../useAnswer'
import BestsellerRow from './BestsellerRow.vue'
import { byScore } from './bestsellers'
import { useCountry } from './country'
import { isRead } from './places'
import { useGenres } from './useGenres'

const { t } = useI18n()
const { query } = useRoute()
const { country: kept, countries } = useCountry()
/** The list that a link leads to, which the reader's own country doesn't change for. */
const linked = ref(countries.value.some(({ id }) => id === query.country) ? String(query.country) : '')
const country = computed({
  get: () => linked.value || kept.value,
  set: (value: string) => {
    linked.value = ''
    kept.value = value
  },
})
const { genres } = useGenres()
const { answer, isLoading, failed, load } = useAnswer<Bestsellers>(() =>
  country.value ? `/api/v1/bookduet/website/bestsellers?country=${country.value}` : null,
)
const { hidesRatings } = useWebsiteChoice()

const isAudio = ref(String(query.audio === 'true'))
const genre = ref('')
const chosenList = ref(typeof query.list === 'string' ? query.list : '')
const hidesRead = useLocalStorage('bookduet-bestsellers-hide-read', false)

const lists = computed(() => (answer.value?.lists ?? []).filter((list) => String(list.audio) === isAudio.value))
const list = computed(() => lists.value.find(({ id }) => id === chosenList.value) ?? lists.value[0])
const books = computed(() =>
  (list.value?.books ?? []).filter((book) => (!genre.value || book.genres.includes(genre.value)) && !(hidesRead.value && isRead(book))),
)
const ordered = computed(() => byScore(books.value, hidesRatings.value))
/** Only the genres that some book of the list has. */
const there = computed(() => genres.value.filter(({ id }) => list.value?.books.some((book) => book.genres.includes(id)) || id === genre.value))

function handleList(id: string | number) {
  chosenList.value = String(id)
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <Select
      v-if="lists.length > 1"
      :model-value="list?.id"
      :aria-label="t('bookduet.discover.list')"
      class="w-auto max-w-full"
      @update:model-value="handleList"
    >
      <option v-for="each in lists" :key="each.id" :value="each.id">{{ each.name }}</option>
    </Select>
    <span v-else-if="list" class="px-1 text-sm font-medium text-foreground">{{ list.name }}</span>
    <Select v-model="country" :aria-label="t('bookduet.discover.country')" class="w-auto max-w-full">
      <option v-for="each in countries" :key="each.id" :value="each.id">{{ each.name }}</option>
    </Select>
    <Select v-model="genre" :aria-label="t('bookduet.discover.genre')" class="w-auto max-w-full">
      <option value="">{{ t('bookduet.discover.allGenres') }}</option>
      <option v-for="each in there" :key="each.id" :value="each.id">{{ each.name }}</option>
    </Select>
    <Select v-model="isAudio" :aria-label="t('bookduet.discover.kind')" class="w-auto">
      <option value="false">{{ t('bookduet.discover.books') }}</option>
      <option value="true">{{ t('bookduet.discover.audiobooks') }}</option>
    </Select>
    <label class="ms-auto flex items-center gap-2 text-sm text-muted-foreground">
      <input v-model="hidesRead" type="checkbox" class="size-4 accent-primary" />
      {{ t('bookduet.discover.hideRead') }}
    </label>
  </div>

  <p v-if="failed" role="alert" class="text-destructive">
    {{ t('bookduet.discover.failed') }}
    <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
  </p>
  <p v-else-if="!answer" role="status" class="text-muted-foreground">{{ t('bookduet.discover.loading') }}</p>
  <p v-else-if="!list && !answer.isAll" role="status" class="text-muted-foreground">
    {{ t('bookduet.discover.shopsSilent') }}
    <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
  </p>
  <p v-else-if="!list" class="text-muted-foreground">{{ t('bookduet.discover.noList') }}</p>
  <template v-else>
    <p v-if="books.length === 0" class="text-muted-foreground">{{ t('bookduet.discover.nothingLeft') }}</p>
    <div v-else class="overflow-hidden rounded-lg border border-border bg-card" :aria-busy="isLoading">
      <table class="w-full text-sm">
        <thead class="text-left text-xs text-muted-foreground">
          <tr class="border-b border-border">
            <th class="w-10">
              <span class="sr-only">{{ t('bookduet.discover.place') }}</span>
            </th>
            <th class="w-14">
              <span class="sr-only">{{ t('bookduet.discover.cover') }}</span>
            </th>
            <th class="px-3 py-2 font-normal">{{ t('bookduet.discover.book') }}</th>
            <th v-if="!hidesRatings" class="px-3 py-2 font-normal max-sm:hidden">{{ t('bookduet.discover.scoreColumn') }}</th>
            <th class="px-3 py-2 font-normal max-md:hidden">{{ t('bookduet.discover.inShop') }}</th>
            <th class="w-24">
              <span class="sr-only">{{ t('bookduet.discover.yours') }}</span>
            </th>
          </tr>
        </thead>
        <tbody class="divide-y divide-border">
          <BestsellerRow v-for="(book, at) in ordered.rated" :key="book.key" :book="book" :number="at + 1" />
        </tbody>
        <tbody v-if="ordered.unrated.length" class="divide-y divide-border border-t border-border">
          <tr>
            <th colspan="6" scope="rowgroup" class="px-4 py-2 text-left font-normal text-muted-foreground">{{ t('bookduet.discover.nobody') }}</th>
          </tr>
          <BestsellerRow v-for="book in ordered.unrated" :key="book.key" :book="book" />
        </tbody>
      </table>
    </div>
    <p class="text-xs text-muted-foreground">
      {{ t('bookduet.discover.source', { list: list.name, when: formatDateTime(list.updatedAt) }) }}
    </p>
  </template>
</template>
