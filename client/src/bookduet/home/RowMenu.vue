<script setup lang="ts">
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { ArrowDown, ArrowUp, EllipsisVertical, House, X } from '@lucide/vue'
import type { HomePart } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { ARRANGE, nameOf } from './parts'
import { useHome } from './useHome'

/** What can be done with a row: on Home itself it can be moved too. */
const props = defineProps<{ part: HomePart; name: string; onHome?: boolean }>()
const { t } = useI18n()
const { home, has, ask, add, takeAway, moveTo, placeBeside } = useHome()
onMounted(ask)

function handleAway() {
  void takeAway(props.part)
  if (props.onHome) toast.success(t('bookduet.home.removed', { name: nameOf(props.part) }))
}

/** The button that opened it went away with its row. */
function handleClosed(event: Event) {
  if (!props.onHome || has(props.part)) return
  event.preventDefault()
  document.getElementById(ARRANGE)?.focus()
}
</script>

<template>
  <DropdownMenu>
    <DropdownMenuTrigger as-child>
      <Button type="button" variant="ghost" size="icon-sm" :disabled="!home" :aria-label="t('bookduet.home.menu', { name })">
        <EllipsisVertical class="size-4" aria-hidden="true" />
      </Button>
    </DropdownMenuTrigger>
    <DropdownMenuContent align="end" @close-auto-focus="handleClosed">
      <template v-if="onHome">
        <DropdownMenuItem :disabled="placeBeside(part, -1) < 0" @select="moveTo(part, placeBeside(part, -1))">
          <ArrowUp aria-hidden="true" />{{ t('bookduet.home.up') }}
        </DropdownMenuItem>
        <DropdownMenuItem :disabled="placeBeside(part, 1) < 0" @select="moveTo(part, placeBeside(part, 1))">
          <ArrowDown aria-hidden="true" />{{ t('bookduet.home.down') }}
        </DropdownMenuItem>
      </template>
      <DropdownMenuItem v-if="has(part)" @select="handleAway"><X aria-hidden="true" />{{ t('bookduet.home.away') }}</DropdownMenuItem>
      <DropdownMenuItem v-else @select="add(part)"><House aria-hidden="true" />{{ t('bookduet.home.show') }}</DropdownMenuItem>
    </DropdownMenuContent>
  </DropdownMenu>
</template>
