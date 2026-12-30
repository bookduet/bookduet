<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import type { RatingSource, RatingSources } from '@bookorbit/types'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import { formatNumber } from '@/i18n/formatters'
import { useAuth } from '@/features/auth/composables/useAuth'
import { send, sendOrWhy, useAnswer } from '../useAnswer'
import SourceRow from './SourceRow.vue'
import { forgetLibraryScores } from './useLibraryScore'
import { useWebsiteChoice } from './useWebsiteChoice'

const { t } = useI18n()
const { user } = useAuth()
const { choice, ask, choose } = useWebsiteChoice()
const isOwner = computed(() => user.value?.isSuperuser === true)
const { answer, failed, load } = useAnswer<RatingSources>(() => (isOwner.value ? '/api/v1/bookduet/website/sources' : null))
const isBusy = ref(false)

onMounted(ask)

/** In two columns. */
const columns = computed(() => {
  const all = answer.value?.sources ?? []
  const official = all.filter((source) => !source.isUnofficial)
  const asked = { id: 'asked', sources: official.filter((source) => source.rates) }
  const lists = { id: 'lists', sources: official.filter((source) => source.hasLists && !source.rates) }
  const unofficial = { id: 'unofficial', sources: all.filter((source) => source.isUnofficial) }
  return [[asked, lists], [unofficial]]
})
const library = computed(() => answer.value?.library)
const done = computed(() => (library.value?.all ? library.value.done / library.value.all : 0))
const howFar = computed(() => {
  const { done, all, daysLeft } = library.value!
  const counts = { done: formatNumber(done), all: formatNumber(all) }
  return done >= all ? t('bookduet.ratings.allDone', counts) : t('bookduet.ratings.progress', { ...counts, count: daysLeft })
})

async function change(act: () => Promise<boolean | string>) {
  isBusy.value = true
  const done = await act()
  if (done !== true) toast.error(done || t('bookduet.discover.notSaved'))
  isBusy.value = false
}

const handleShow = (showsRatings: boolean) => change(() => choose({ showsRatings }))

function handleSource({ id }: RatingSource, changed: object) {
  return change(async () => {
    const { isDone, error } = await sendOrWhy(`/api/v1/bookduet/website/sources/${id}`, 'PUT', changed)
    if (!isDone) return error === 'REQUEST_ENCRYPTION_KEY_MISSING' && t('bookduet.ratings.noEncryption')
    forgetLibraryScores()
    await load()
    return true
  })
}

function handleLibrary(on: boolean) {
  return change(async () => {
    const isDone = await send('/api/v1/bookduet/library', 'PUT', { on })
    await load()
    return isDone
  })
}
</script>

<template>
  <div class="flex flex-col gap-4">
    <section class="flex items-center gap-3 rounded-lg border border-border bg-card p-4">
      <div class="min-w-0 flex-1">
        <p id="bookduet-show-ratings" class="font-semibold text-foreground">{{ t('bookduet.ratings.show') }}</p>
        <p id="bookduet-show-ratings-hint" class="text-sm text-muted-foreground">{{ t('bookduet.ratings.showHint') }}</p>
      </div>
      <ToggleSwitch
        :model-value="choice?.showsRatings ?? true"
        :disabled="isBusy || !choice"
        aria-labelledby="bookduet-show-ratings"
        aria-describedby="bookduet-show-ratings-hint"
        @update:model-value="handleShow"
      />
    </section>

    <p v-if="!isOwner" class="text-sm text-muted-foreground">{{ t('bookduet.ratings.ownerOnly') }}</p>
    <p v-else-if="failed" role="alert" class="text-destructive">
      {{ t('bookduet.discover.failed') }}
      <button type="button" class="underline" @click="load">{{ t('bookduet.discover.again') }}</button>
    </p>
    <template v-else-if="answer">
      <div class="grid items-start gap-4 lg:grid-cols-2">
        <div v-for="(groups, at) in columns" :key="at" class="flex flex-col gap-4 rounded-lg border border-border bg-card p-4">
          <section v-for="group in groups" :key="group.id" :aria-labelledby="`ratings-${group.id}`">
            <h2 :id="`ratings-${group.id}`" class="font-semibold text-foreground">{{ t(`bookduet.ratings.groups.${group.id}`) }}</h2>
            <ul>
              <SourceRow v-for="source in group.sources" :key="source.id" :source="source" :is-busy="isBusy" @change="handleSource(source, $event)" />
            </ul>
          </section>
        </div>
      </div>
      <section v-if="library" class="rounded-lg border border-border bg-card p-4">
        <div class="flex items-center gap-3">
          <div class="min-w-0 flex-1">
            <p id="bookduet-rate-library" class="font-semibold text-foreground">{{ t('bookduet.ratings.library') }}</p>
            <p id="bookduet-rate-library-hint" class="text-sm text-muted-foreground">{{ howFar }}</p>
          </div>
          <ToggleSwitch
            :model-value="library.on"
            :disabled="isBusy"
            aria-labelledby="bookduet-rate-library"
            aria-describedby="bookduet-rate-library-hint"
            @update:model-value="handleLibrary"
          />
        </div>
        <div class="mt-3 h-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
          <div class="h-full rounded-full bg-primary" :style="{ width: `${done * 100}%` }" />
        </div>
      </section>
    </template>
  </div>
</template>
