<script setup lang="ts">
import { computed, ref, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { Plus, X } from '@lucide/vue'
import type { GenreChoice, Liking, LikingKind } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'

/** Genres, authors and themes, each with a way to take it out, and one to add more. */
const props = defineProps<{ title: string; all: readonly Liking[]; genres: readonly GenreChoice[]; busy: boolean; removable: boolean }>()
const emit = defineEmits<{ change: [all: Liking[]] }>()
const { t } = useI18n()
const id = useId()

const isAdding = ref(false)
const name = ref('')
const nameOf = ({ kind, name: said }: Liking) => (kind === 'Genre' ? (props.genres.find((genre) => genre.id === said)?.name ?? said) : said)
const left = computed(() => props.genres.filter((genre) => !props.all.some(({ kind, name: said }) => kind === 'Genre' && said === genre.id)))
const chip = 'inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-sm'
const colours = (kind: LikingKind) =>
  kind === 'Genre' ? 'border-primary/40 bg-primary/15 font-semibold text-primary' : 'border-border text-foreground'

function add(kind: LikingKind, said: string) {
  const already = props.all.some((each) => each.kind === kind && each.name.toLowerCase() === said.toLowerCase())
  if (said && !already) emit('change', [...props.all, { kind, name: said }])
}

function handleNamed(kind: 'Author' | 'Theme') {
  add(kind, name.value.trim())
  name.value = ''
}
</script>

<template>
  <div role="group" :aria-labelledby="id">
    <h3 :id="id" class="mb-2.5 font-semibold text-foreground">{{ title }}</h3>
    <ul class="flex flex-wrap gap-2">
      <li v-for="liking in all" :key="`${liking.kind}|${liking.name}`" :class="[chip, colours(liking.kind)]">
        {{ nameOf(liking) }}
        <button
          v-if="removable || isAdding"
          type="button"
          class="-me-1 rounded-full p-0.5 hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring"
          :disabled="busy"
          :aria-label="t('bookduet.taste.takeOut', { name: nameOf(liking) })"
          @click="
            emit(
              'change',
              all.filter((each) => each !== liking),
            )
          "
        >
          <X class="size-3.5" aria-hidden="true" />
        </button>
      </li>
      <li>
        <button
          type="button"
          class="hover:bg-muted focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
          :class="[chip, 'border-border text-foreground']"
          :aria-expanded="isAdding"
          :aria-label="isAdding ? undefined : t('bookduet.taste.addTo', { title })"
          @click="isAdding = !isAdding"
        >
          <template v-if="isAdding">{{ t('bookduet.taste.ready') }}</template>
          <template v-else><Plus class="size-3.5" aria-hidden="true" />{{ t('bookduet.taste.add') }}</template>
        </button>
      </li>
    </ul>
    <div v-if="isAdding" class="mt-3 flex flex-col gap-3 rounded-md border border-border p-3">
      <ul class="flex flex-wrap gap-1.5" :aria-label="t('bookduet.discover.genre')">
        <li v-for="genre in left" :key="genre.id">
          <button
            type="button"
            class="rounded-full border border-border px-2.5 py-0.5 text-sm text-foreground hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring"
            :disabled="busy"
            @click="add('Genre', genre.id)"
          >
            {{ genre.name }}
          </button>
        </li>
      </ul>
      <form class="flex flex-wrap gap-2" @submit.prevent="handleNamed('Author')">
        <Input
          v-model="name"
          class="min-w-40 flex-1"
          maxlength="200"
          autocomplete="off"
          :aria-label="t('bookduet.taste.authorOrTheme')"
          :placeholder="t('bookduet.taste.authorOrTheme')"
        />
        <Button type="submit" variant="secondary" :disabled="busy || !name.trim()">{{ t('bookduet.taste.asAuthor') }}</Button>
        <Button type="button" variant="secondary" :disabled="busy || !name.trim()" @click="handleNamed('Theme')">
          {{ t('bookduet.taste.asTheme') }}
        </Button>
      </form>
    </div>
  </div>
</template>
