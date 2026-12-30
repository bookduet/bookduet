<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { RatingSource } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import { SECRET_INPUT_ATTRS } from '@/lib/secret-input'

const props = defineProps<{ source: RatingSource; isBusy: boolean }>()
const emit = defineEmits<{ change: [change: { on?: boolean; lists?: boolean; token?: string }] }>()
const { t, te } = useI18n()
const id = useId()

/** It answers nothing without one. */
const lacksKey = computed(() => props.source.needsKey && !props.source.hasKey)

const about = computed(() => {
  const { source } = props
  const own = `bookduet.ratings.about.${source.id}`
  const said = [
    te(own) ? t(own) : '',
    source.ratesNarration ? t('bookduet.ratings.narration') : '',
    source.isUnofficial ? t('bookduet.ratings.unofficial') : '',
    source.needsKey ? t(source.hasKey ? 'bookduet.ratings.hasKey' : 'bookduet.ratings.needsKey') : '',
  ]
  return said.filter(Boolean).join(' ')
})

const isAsking = ref(false)
const token = ref('')

const handleKey = () => emit('change', { token: token.value.trim() })

// Only now it is saved: until then it needn't be typed again.
watch(
  () => props.source,
  () => {
    token.value = ''
    isAsking.value = false
  },
)
</script>

<template>
  <li class="py-3">
    <div class="flex items-center gap-3">
      <div class="min-w-0 flex-1">
        <p :id="`${id}-name`" class="font-semibold text-foreground">{{ source.name }}</p>
        <p v-if="about" :id="`${id}-about`" class="text-sm text-muted-foreground">{{ about }}</p>
      </div>
      <Button v-if="source.needsKey" type="button" size="sm" variant="secondary" :aria-expanded="isAsking" @click="isAsking = !isAsking">
        {{ t(source.hasKey ? 'bookduet.ratings.change' : 'bookduet.ratings.addKey') }}
      </Button>
      <ToggleSwitch
        :model-value="source.isOn && !lacksKey"
        :disabled="isBusy || lacksKey"
        :aria-labelledby="`${id}-name`"
        :aria-describedby="about ? `${id}-about` : undefined"
        @update:model-value="emit('change', { on: $event })"
      />
    </div>
    <form v-if="isAsking" class="mt-2 flex flex-wrap gap-2" @submit.prevent="handleKey">
      <Input
        v-model="token"
        v-bind="SECRET_INPUT_ATTRS"
        type="text"
        class="input-secret min-w-0 flex-1"
        :aria-label="t('bookduet.ratings.keyOf', { name: source.name })"
        :placeholder="t('bookduet.ratings.key')"
      />
      <Button type="submit" size="sm" :disabled="isBusy || (!token.trim() && !source.hasKey)">
        {{ t(token.trim() || !source.hasKey ? 'bookduet.ratings.save' : 'bookduet.ratings.takeKey') }}
      </Button>
    </form>
    <label v-if="source.isUnofficial && source.isOn && source.rates" class="mt-2 flex items-center gap-2 text-sm text-foreground">
      <input
        type="checkbox"
        class="size-4 accent-primary"
        :checked="source.isForLists"
        :disabled="isBusy"
        @change="emit('change', { lists: !source.isForLists })"
      />
      {{ t('bookduet.ratings.forLists') }}
    </label>
  </li>
</template>
