<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { HistoryProfile } from '@bookorbit/types'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { SECRET_INPUT_ATTRS } from '@/lib/secret-input'
import FormDialog from '../FormDialog.vue'
import { send } from '../useAnswer'
import { bringAccount, findProfile } from './bringing'

/** A public profile by its name, or the reader's own account by their key. */
const props = defineProps<{ site: 'fantlab' | 'hardcover' | null }>()
const emit = defineEmits<{ close: []; came: [came: { histories: number[] }] }>()
const { t } = useI18n()

const typed = ref('')
const profile = ref<HistoryProfile | null>(null)
const wrong = ref('')
const isBusy = ref(false)
const isPublic = computed(() => props.site === 'fantlab')
const label = computed(() => t(isPublic.value ? 'bookduet.history.profile' : 'bookduet.history.key'))

/** Which question the dialog waits for. One that was cancelled says nothing more. */
let asked = 0
watch(
  () => props.site,
  () => {
    asked++
    isBusy.value = false
    typed.value = ''
    profile.value = null
    wrong.value = ''
  },
)
watch(typed, () => (profile.value = null))

async function find(site: string, isCancelled: () => boolean) {
  const found = await findProfile(site, typed.value.trim())
  if (isCancelled()) return
  if ('why' in found) wrong.value = t(`bookduet.history.why.${found.why}`)
  else if (found.came) profile.value = found.came
  else wrong.value = t('bookduet.history.nobody')
}

async function bring(site: string, whose: { id?: string; name: string }, isCancelled: () => boolean) {
  const brought = await bringAccount(site, whose)
  if (isCancelled()) return
  if ('why' in brought) wrong.value = t(`bookduet.history.why.${brought.why}`)
  else if ('histories' in brought.came) emit('came', brought.came)
}

async function signIn(site: string, name: string, isCancelled: () => boolean) {
  // One who gave a key before needn't give it again.
  const token = typed.value.trim()
  const isSaved = !token || (await send(`/api/v1/bookduet/sources/${site}`, 'PUT', { token }))
  if (isCancelled()) return
  if (isSaved) await bring(site, { name }, isCancelled)
  else wrong.value = t('bookduet.discover.notSaved')
}

async function handleSubmit() {
  const { site } = props
  if (!site || isBusy.value) return
  const mine = ++asked
  const isCancelled = () => mine !== asked
  isBusy.value = true
  wrong.value = ''
  if (!isPublic.value) await signIn(site, t(`bookduet.history.from.${site}.name`), isCancelled)
  else if (profile.value) await bring(site, { id: profile.value.id, name: profile.value.name }, isCancelled)
  else if (typed.value.trim()) await find(site, isCancelled)
  if (!isCancelled()) isBusy.value = false
}
</script>

<template>
  <FormDialog
    :open="site !== null"
    :title="site ? t(`bookduet.history.from.${site}.name`) : ''"
    :description="site ? t(`bookduet.history.from.${site}.first`) : ''"
    :busy="isBusy"
    @close="emit('close')"
    @submit="handleSubmit"
  >
    <Input v-if="isPublic" v-model="typed" autocomplete="off" maxlength="200" :aria-label="label" :placeholder="label" />
    <Input
      v-else
      v-model="typed"
      v-bind="SECRET_INPUT_ATTRS"
      type="text"
      class="input-secret"
      maxlength="4000"
      :aria-label="label"
      :placeholder="label"
    />
    <p v-if="profile" role="status" class="text-sm text-foreground">
      {{ t('bookduet.history.found', { name: profile.name, count: profile.books }) }}
    </p>
    <p v-else-if="isBusy" role="status" class="text-sm text-muted-foreground">{{ t('bookduet.history.asking') }}</p>
    <p v-if="wrong" role="alert" class="text-sm text-destructive">{{ wrong }}</p>
    <template #buttons>
      <Button type="button" variant="outline" @click="emit('close')">{{ t('common.cancel') }}</Button>
      <Button type="submit" :disabled="isBusy || (isPublic && !typed.trim())">
        {{ t(isPublic && !profile ? 'bookduet.history.find' : 'bookduet.history.bring') }}
      </Button>
    </template>
  </FormDialog>
</template>
