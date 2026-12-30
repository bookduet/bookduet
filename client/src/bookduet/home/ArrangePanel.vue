<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { VueDraggable } from 'vue-draggable-plus'
import { Plus, X } from '@lucide/vue'
import { HOME_PARTS, type HomePart } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetDescription, SheetTitle } from '@/components/ui/sheet'
import BlockGrip from '@/features/dashboard/components/arrange/BlockGrip.vue'
import BestsellerChoice from './BestsellerChoice.vue'
import { nameOf } from './parts'
import { useHome } from './useHome'

/** What is on Home, which changes behind it, and what could be. */
const open = defineModel<boolean>('open', { required: true })
const { t, te } = useI18n()
const { parts, onPhone, has, arrange, add, takeAway, move } = useHome()
const list = useTemplateRef<HTMLElement>('list')
const said = ref('')

const order = computed({ get: () => parts.value, set: (now: HomePart[]) => void arrange([...now]) })
const spare = computed(() => HOME_PARTS.filter((part) => !has(part)))
const aboutOf = (part: HomePart) => (te(`bookduet.home.about.${part}`) ? t(`bookduet.home.about.${part}`) : '')

/** The row is elsewhere now, and the button that was pressed went with it. */
async function focusOn(part: HomePart, button: string) {
  await nextTick()
  list.value?.querySelector<HTMLElement>(`[data-part="${part}"] ${button}`)?.focus()
}

async function handleStep(part: HomePart, by: 1 | -1) {
  void move(part, by)
  await focusOn(part, '[data-grip]')
  said.value = t('bookduet.home.moved', { name: nameOf(part), place: parts.value.indexOf(part) + 1, count: parts.value.length })
}

function handleAway(part: HomePart) {
  void takeAway(part)
  void focusOn(part, '[data-add]')
}

function handleAdd(part: HomePart) {
  void add(part)
  void focusOn(part, '[data-away]')
}

function handleCopy() {
  void arrange([...onPhone.value])
  said.value = t('bookduet.home.copied')
}

function handleDone() {
  open.value = false
}
</script>

<template>
  <Sheet v-model:open="open">
    <SheetContent side="right" hide-close class="w-full max-w-sm gap-0 overflow-y-auto bg-card p-5">
      <div class="flex items-center justify-between gap-3">
        <SheetTitle class="text-xl font-bold">{{ t('bookduet.home.arrangeTitle') }}</SheetTitle>
        <Button type="button" size="sm" @click="handleDone">{{ t('bookduet.home.done') }}</Button>
      </div>
      <SheetDescription class="mt-1 mb-3">{{ t('bookduet.home.arrangeHint') }}</SheetDescription>
      <div ref="list">
        <VueDraggable
          v-model="order"
          tag="ul"
          handle="[data-grip]"
          :animation="150"
          ghost-class="opacity-40"
          class="divide-y divide-border border-b border-border"
        >
          <li v-for="part in parts" :key="part" :data-part="part" class="group/block flex items-center gap-1 py-1.5">
            <BlockGrip :name="nameOf(part)" class="-ms-2" @step="handleStep(part, $event)" />
            <div class="min-w-0 flex-1">
              <p class="text-sm font-semibold text-foreground">{{ nameOf(part) }}</p>
              <BestsellerChoice v-if="part === 'Bestsellers'" />
              <p v-else-if="aboutOf(part)" class="text-sm text-muted-foreground">{{ aboutOf(part) }}</p>
            </div>
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              data-away
              :aria-label="t('bookduet.home.takeAway', { name: nameOf(part) })"
              @click="handleAway(part)"
            >
              <X class="size-4" aria-hidden="true" />
            </Button>
          </li>
        </VueDraggable>
        <template v-if="spare.length">
          <h3 class="mt-5 mb-1 text-xs font-semibold text-muted-foreground">{{ t('bookduet.home.addTo') }}</h3>
          <ul class="divide-y divide-border border-b border-border">
            <li v-for="part in spare" :key="part" :data-part="part" class="flex items-center gap-1 py-1.5">
              <div class="min-w-0 flex-1">
                <p class="text-sm font-semibold text-foreground">{{ nameOf(part) }}</p>
                <p v-if="aboutOf(part)" class="text-sm text-muted-foreground">{{ aboutOf(part) }}</p>
              </div>
              <Button
                type="button"
                variant="ghost"
                size="icon-sm"
                data-add
                class="text-primary"
                :aria-label="t('bookduet.home.add', { name: nameOf(part) })"
                @click="handleAdd(part)"
              >
                <Plus class="size-4" aria-hidden="true" />
              </Button>
            </li>
          </ul>
        </template>
      </div>
      <Button v-if="onPhone.length" type="button" variant="link" class="mt-2 self-start px-0" @click="handleCopy">
        {{ t('bookduet.home.copyPhone') }}
      </Button>
      <p role="status" class="sr-only">{{ said }}</p>
    </SheetContent>
  </Sheet>
</template>
