<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Select } from '@/components/ui/select'
import { formatLanguageName, formatNumber } from '@/i18n/formatters'
import { useGenres } from './useGenres'

/** The genre, the language, how good and how often rated, and whether only one's own. */
const props = defineProps<{ wish: Record<'genre' | 'language' | 'above' | 'atLeast' | 'mine', string>; short?: boolean }>()
const emit = defineEmits<{ choose: [name: keyof typeof props.wish, value: string] }>()
const { t } = useI18n()
const { genres } = useGenres()

/** The ones most read, before all the others. */
const FIRST = ['science-fiction', 'fantasy', 'classics', 'fiction', 'crime', 'humour']
const LANGUAGES = ['en', 'ru', 'de', 'fr', 'es', 'it', 'pl', 'uk', 'pt', 'nl', 'ja', 'zh']
const SCORES = ['3.5', '4', '4.2', '4.5']
const RATINGS = ['100', '1000', '10000']

const showsAll = ref(false)
const shown = computed(() => {
  if (showsAll.value) return genres.value
  const first = FIRST.flatMap((id) => genres.value.find((genre) => genre.id === id) ?? [])
  const chosen = genres.value.filter(({ id }) => id === props.wish.genre && !FIRST.includes(id))
  return [...first, ...chosen]
})
const chip = 'rounded-full border px-3 py-1 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring'
const colours = (isOn: boolean) =>
  isOn ? 'border-primary/40 bg-primary/15 font-semibold text-primary' : 'border-border text-foreground hover:bg-muted'

function handleGenre(id: string) {
  emit('choose', 'genre', props.wish.genre === id ? '' : id)
}
</script>

<template>
  <div role="group" :aria-label="t('bookduet.discover.genre')" class="flex flex-wrap gap-2">
    <button
      v-for="genre in shown"
      :key="genre.id"
      type="button"
      :aria-pressed="wish.genre === genre.id"
      :class="[chip, colours(wish.genre === genre.id)]"
      @click="handleGenre(genre.id)"
    >
      {{ genre.name }}
    </button>
    <button type="button" :aria-expanded="showsAll" :class="[chip, colours(false)]" @click="showsAll = !showsAll">
      {{ t(showsAll ? 'bookduet.discover.fewerGenres' : 'bookduet.discover.moreGenres') }}
    </button>
  </div>
  <div class="flex flex-wrap items-center gap-2">
    <Select
      :model-value="wish.language"
      :aria-label="t('bookduet.discover.language')"
      class="w-auto max-w-full"
      @update:model-value="emit('choose', 'language', String($event))"
    >
      <option value="">{{ t('bookduet.discover.anyLanguage') }}</option>
      <option v-for="language in LANGUAGES" :key="language" :value="language">{{ formatLanguageName(language) }}</option>
    </Select>
    <template v-if="!short">
      <Select
        :model-value="wish.above"
        :aria-label="t('bookduet.discover.scoreColumn')"
        class="w-auto"
        @update:model-value="emit('choose', 'above', String($event))"
      >
        <option value="">{{ t('bookduet.discover.anyScore') }}</option>
        <option v-for="score in SCORES" :key="score" :value="score">
          {{ t('bookduet.discover.andUp', { score: formatNumber(Number(score)) }) }}
        </option>
      </Select>
      <Select
        :model-value="wish.atLeast"
        :aria-label="t('bookduet.discover.howMany')"
        class="w-auto"
        @update:model-value="emit('choose', 'atLeast', String($event))"
      >
        <option value="">{{ t('bookduet.discover.anyRatings') }}</option>
        <option v-for="many in RATINGS" :key="many" :value="many">
          {{ t('bookduet.discover.orMore', { count: formatNumber(Number(many)) }) }}
        </option>
      </Select>
    </template>
    <div role="group" :aria-label="t('bookduet.discover.whose')" class="ms-auto flex gap-2">
      <button
        v-for="mine in ['true', 'false']"
        :key="mine"
        type="button"
        :aria-pressed="wish.mine === mine"
        :class="[chip, colours(wish.mine === mine)]"
        @click="emit('choose', 'mine', mine)"
      >
        {{ t(mine === 'true' ? 'bookduet.discover.myLibrary' : 'bookduet.discover.everything') }}
      </button>
    </div>
  </div>
</template>
