<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { BookOpen, CalendarDays, EllipsisVertical, Replace, UserX } from '@lucide/vue'
import type { ReadBook } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import PersonalRatingStars from '@/features/book/components/PersonalRatingStars.vue'
import { pageOf } from '../discover/places'
import ShownCover from '../discover/ShownCover.vue'
import { dayName, timeOf } from '../times'
import { nameOfSource } from '../whence'

const props = defineProps<{ book: ReadBook; busy: boolean }>()
const emit = defineEmits<{ rate: [stars: number | null]; date: []; match: []; notMine: [] }>()
const { t } = useI18n()

const link = computed(() => (props.book.bookId || props.book.key ? pageOf({ key: props.book.key ?? '', bookId: props.book.bookId }) : null))
/** A book of the library keeps the reader's stars, and so does a history. */
const canRate = computed(() => props.book.bookId !== undefined || props.book.past !== undefined)
const isRating = ref(false)
const whence = computed(() => [nameOfSource(props.book.source), props.book.minutes ? timeOf(props.book.minutes) : ''].filter(Boolean).join(', '))
const day = computed(() => (props.book.on ? dayName(props.book.on) : t('bookduet.reading.noDay')))
const author = computed(() => [props.book.author, props.book.bookId ? '' : t('bookduet.reading.notInLibrary')].filter(Boolean).join('. '))
</script>

<template>
  <li class="flex items-center gap-4 py-2 text-sm">
    <ShownCover :book="book" plain class="w-9! shrink-0" />
    <div class="flex min-w-0 flex-1 flex-col gap-x-4 gap-y-0.5 md:flex-row md:items-center">
      <div class="min-w-0 flex-1">
        <RouterLink v-if="link" :to="link" class="font-semibold break-words text-foreground hover:underline">{{ book.title }}</RouterLink>
        <span v-else class="font-semibold break-words text-foreground">{{ book.title }}</span>
        <span class="block break-words text-muted-foreground">{{ author }}</span>
      </div>
      <span class="text-muted-foreground md:w-36">{{ day }}</span>
      <span class="text-muted-foreground md:w-36">{{ whence }}</span>
    </div>
    <div class="flex w-24 shrink-0 justify-start">
      <Button v-if="canRate && !book.stars && !isRating" type="button" variant="ghost" size="sm" class="text-primary" @click="isRating = true">
        {{ t('bookduet.reading.rate') }}
      </Button>
      <PersonalRatingStars
        v-else-if="canRate || book.stars"
        :rating="book.stars ?? null"
        :interactive="canRate"
        :disabled="busy"
        @rate="emit('rate', $event)"
      />
    </div>
    <DropdownMenu>
      <DropdownMenuTrigger as-child>
        <Button
          type="button"
          variant="ghost"
          size="icon-sm"
          :disabled="busy || (!link && book.past === undefined)"
          :aria-label="t('bookduet.reading.more', { title: book.title })"
        >
          <EllipsisVertical class="size-4" aria-hidden="true" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        <DropdownMenuItem v-if="link" as-child>
          <RouterLink :to="link"
            ><BookOpen aria-hidden="true" />{{ t(book.bookId ? 'bookduet.reading.openToFix' : 'bookduet.reading.open') }}</RouterLink
          >
        </DropdownMenuItem>
        <template v-if="book.past !== undefined">
          <DropdownMenuItem @select="emit('date')"><CalendarDays aria-hidden="true" />{{ t('bookduet.reading.fixDate') }}</DropdownMenuItem>
          <DropdownMenuItem @select="emit('match')"><Replace aria-hidden="true" />{{ t('bookduet.reading.wrongMatch') }}</DropdownMenuItem>
          <DropdownMenuItem @select="emit('notMine')"><UserX aria-hidden="true" />{{ t('bookduet.reading.notMine') }}</DropdownMenuItem>
        </template>
      </DropdownMenuContent>
    </DropdownMenu>
  </li>
</template>
