<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { BookOffer, BookOffers } from '@bookorbit/types'
import { Select } from '@/components/ui/select'
import { useAnswer } from '../useAnswer'
import { useCountry } from './country'

const props = defineProps<{ bookKey: string }>()
const { t } = useI18n()
const { country, countries } = useCountry()
const { answer, isLoading, failed, load } = useAnswer<BookOffers>(() =>
  country.value ? `/api/v1/bookduet/website/books/${encodeURIComponent(props.bookKey)}/offers?country=${country.value}` : null,
)

const kindOf = ({ audio, rights }: BookOffer) => t(`bookduet.discover.offer.${audio ? 'audio' : 'book'}${rights}`)
</script>

<template>
  <section class="rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-offers">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <h2 id="bookduet-offers" class="font-semibold text-foreground">{{ t('bookduet.discover.where') }}</h2>
      <Select v-model="country" :aria-label="t('bookduet.discover.country')" class="w-auto max-w-full">
        <option v-for="each in countries" :key="each.id" :value="each.id">{{ each.name }}</option>
      </Select>
    </div>
    <p v-if="failed" role="alert" class="mt-3 text-sm text-destructive">{{ t('bookduet.discover.failed') }}</p>
    <p v-else-if="!answer" role="status" class="mt-3 text-sm text-muted-foreground">{{ t('bookduet.discover.askingShops') }}</p>
    <p v-else-if="answer.offers.length === 0 && answer.isAll" class="mt-3 text-sm text-muted-foreground">{{ t('bookduet.discover.noShops') }}</p>
    <ul v-else-if="answer.offers.length" class="mt-2 divide-y divide-border" :aria-busy="isLoading">
      <li v-for="offer in answer.offers" :key="offer.address" class="flex items-center gap-4 py-2 text-sm">
        <span class="w-32 shrink-0 font-semibold break-words text-foreground max-sm:w-24">{{ offer.name }}</span>
        <span class="min-w-0 flex-1 text-muted-foreground">{{ kindOf(offer) }}</span>
        <span class="text-foreground tabular-nums">{{ offer.isFree ? t('bookduet.discover.free') : offer.price }}</span>
        <a
          :href="offer.address"
          target="_blank"
          rel="noopener noreferrer"
          :aria-label="t('bookduet.discover.openAt', { name: offer.name })"
          class="rounded-md bg-primary/15 px-3 py-1.5 text-xs font-semibold text-primary hover:bg-primary/25"
        >
          {{ t('bookduet.discover.open') }}
        </a>
      </li>
    </ul>
    <p v-if="!failed && answer && !answer.isAll" role="status" class="mt-3 text-sm text-muted-foreground">
      {{ t('bookduet.discover.shopsSilent') }}
      <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
    </p>
  </section>
</template>
