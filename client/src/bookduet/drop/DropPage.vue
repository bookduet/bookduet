<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { toast } from 'vue-sonner'
import { FolderInput } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Select } from '@/components/ui/select'
import DropQuestionCard from './DropQuestionCard.vue'
import DropReportRow from './DropReportRow.vue'
import { useDrops } from './useDrops'

const { t } = useI18n()
const { drops, failed, choose, answer } = useDrops()

const isBusy = ref(false)
const status = ref('')
const questions = useTemplateRef('questions')
const recent = useTemplateRef('recent')
const library = computed(() => drops.value?.library?.name ?? '')
const libraries = computed(() => drops.value?.libraries ?? [])
const problem = computed(() => {
  const what = drops.value?.problem
  if (!what) return ''
  return t(`bookduet.drop.problems.${what === 'library' && libraries.value.length === 0 ? 'none' : what}`, { library: library.value })
})
const canChoose = computed(() => libraries.value.length > (drops.value?.problem === 'library' ? 0 : 1))
const chosen = ref<string | number>(0)
const showChosen = () => (chosen.value = drops.value?.library?.id ?? 0)
watch(() => drops.value?.library?.id, showChosen, { immediate: true })

async function doing(act: () => ReturnType<typeof answer>): Promise<boolean> {
  isBusy.value = true
  const how = await act()
  isBusy.value = false
  if (how !== 'done') toast.error(t(`bookduet.drop.errors.${how === 'failed' ? 'save' : how}`))
  return how === 'done'
}

async function handleChoose(id: string | number) {
  if (Number(id)) await doing(() => choose(Number(id)))
  showChosen()
}

async function handleAnswer(id: number, same: boolean) {
  const at = drops.value?.questions.findIndex((question) => question.id === id) ?? -1
  const title = drops.value?.questions[at]?.dropped.title ?? ''
  status.value = same ? t('bookduet.drop.merging', { title }) : ''
  const isDone = await doing(() => answer(id, same))
  status.value = isDone ? t(same ? 'bookduet.drop.merged' : 'bookduet.drop.kept', { title }) : ''
  await nextTick()
  // The button went away with its question. Whoever uses the keyboard goes on at the next one, unless they are elsewhere by now.
  if (document.activeElement !== document.body) return
  const cards = questions.value?.children ?? []
  const next = cards[Math.min(at, cards.length - 1)] ?? recent.value
  if (next instanceof HTMLElement) next.focus({ preventScroll: true })
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-3xl flex-col gap-6 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.drop.title')" :icon="FolderInput" />

    <p v-if="failed" role="alert" class="text-destructive">{{ t('bookduet.drop.errors.load') }}</p>

    <template v-if="drops">
      <p v-if="problem" role="alert" class="rounded-lg border border-destructive/40 bg-destructive/10 p-4 text-foreground">{{ problem }}</p>

      <section class="flex flex-col gap-3">
        <p v-if="library" class="text-foreground">{{ t('bookduet.drop.intro', { library }) }}</p>
        <p class="flex flex-wrap items-baseline gap-x-2">
          <span class="text-sm text-muted-foreground">{{ t('bookduet.drop.folder') }}</span>
          <code class="rounded bg-muted px-2 py-1 text-sm break-all text-foreground">{{ drops.path }}</code>
        </p>
        <p class="text-sm text-muted-foreground">{{ t('bookduet.drop.waits') }}</p>
        <label v-if="canChoose" class="flex max-w-sm flex-col gap-1 text-sm text-muted-foreground">
          {{ t('bookduet.drop.library') }}
          <Select v-model="chosen" :disabled="isBusy" @update:model-value="handleChoose">
            <option :value="0" disabled>{{ t('bookduet.drop.choose') }}</option>
            <option v-for="each in libraries" :key="each.id" :value="each.id">{{ each.name }}</option>
          </Select>
        </label>
      </section>

      <p role="status" class="text-sm text-foreground empty:hidden">{{ status }}</p>

      <section v-if="drops.questions.length > 0" aria-labelledby="drop-questions">
        <h2 id="drop-questions" class="text-lg font-semibold text-foreground">
          {{ t('bookduet.drop.questions', { count: drops.waiting }) }}
        </h2>
        <p class="mb-3 text-sm text-muted-foreground">{{ t('bookduet.drop.questionsHint') }}</p>
        <ul ref="questions" class="flex flex-col gap-3">
          <DropQuestionCard v-for="question in drops.questions" :key="question.id" :question="question" :is-busy="isBusy" @answer="handleAnswer" />
        </ul>
      </section>

      <section v-if="drops.problems.length > 0" aria-labelledby="drop-problems">
        <h2 id="drop-problems" class="text-lg font-semibold text-foreground">{{ t('bookduet.drop.left') }}</h2>
        <ul class="divide-y divide-border">
          <DropReportRow v-for="report in drops.problems" :key="report.id" :report="report" />
        </ul>
      </section>

      <section aria-labelledby="drop-recent">
        <h2 id="drop-recent" ref="recent" tabindex="-1" class="outline-none text-lg font-semibold text-foreground">
          {{ t('bookduet.drop.recent') }}
        </h2>
        <p v-if="drops.recent.length === 0" class="text-muted-foreground">{{ t('bookduet.drop.nothing') }}</p>
        <ul v-else class="divide-y divide-border">
          <DropReportRow v-for="report in drops.recent" :key="report.id" :report="report" />
        </ul>
      </section>
    </template>
  </div>
</template>
