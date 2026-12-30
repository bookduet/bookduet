<script setup lang="ts">
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import type { BookRatings } from '@bookorbit/types'
import { formatCompactNumber, formatNumber } from '@/i18n/formatters'
import { useWebsiteChoice } from '../ratings/useWebsiteChoice'

/** What each site gives, in its own numbers and on our scale. */
defineProps<{ ratings: BookRatings | null }>()
const { t } = useI18n()
const { hidesRatings, ask } = useWebsiteChoice()
onMounted(ask)

const short = (value: number) => formatNumber(value, { maximumFractionDigits: 1 })
const ours = (value: number) => formatNumber(value, { minimumFractionDigits: 1, maximumFractionDigits: 1 })
</script>

<template>
  <section v-if="!hidesRatings" class="flex flex-col gap-4 rounded-lg border border-border bg-card p-4" aria-labelledby="bookduet-ratings">
    <h2 id="bookduet-ratings" class="flex flex-wrap items-baseline gap-x-2 font-semibold text-foreground">
      {{ t('bookduet.discover.ratings') }}
      <span v-if="ratings" class="text-sm font-normal text-muted-foreground">
        {{ t('bookduet.discover.fromSites', { ratings: formatNumber(ratings.ratings), count: ratings.sources.length }) }}
      </span>
    </h2>
    <p v-if="!ratings" class="text-sm text-muted-foreground">{{ t('bookduet.discover.unrated') }}</p>
    <template v-else>
      <ul class="flex flex-col gap-3">
        <li v-for="site in ratings.sources" :key="site.id" class="text-sm">
          <div class="flex flex-wrap items-baseline justify-between gap-x-3">
            <a
              v-if="site.address"
              :href="site.address"
              target="_blank"
              rel="noopener noreferrer"
              class="font-semibold text-foreground hover:underline"
            >
              {{ site.name }}
            </a>
            <span v-else class="font-semibold text-foreground">{{ site.name }}</span>
            <span class="text-xs text-muted-foreground">
              {{
                t('bookduet.discover.gives', {
                  value: short(site.value),
                  outOf: formatNumber(site.outOf),
                  ratings: formatCompactNumber(site.ratings),
                })
              }}
            </span>
          </div>
          <div class="flex items-center gap-3">
            <span class="h-1 flex-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
              <span class="block h-full rounded-full bg-primary" :style="{ width: `${(site.ours / 5) * 100}%` }" />
            </span>
            <span class="font-semibold text-foreground tabular-nums">{{ ours(site.ours) }}</span>
          </div>
        </li>
      </ul>
      <p class="text-xs text-muted-foreground">{{ t('bookduet.discover.scale') }}</p>
    </template>
  </section>
</template>
