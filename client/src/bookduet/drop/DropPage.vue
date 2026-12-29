<script setup lang="ts">
import { computed, ref } from 'vue'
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
const library = computed(() => drops.value?.library?.name ?? '')
const problem = computed(() => (drops.value?.problem ? t(`bookduet.drop.problems.${drops.value.problem}`, { library: library.value }) : ''))
const canChoose = computed(() => (drops.value?.libraries.length ?? 0) > 1 || drops.value?.problem === 'library')

async function doing(act: () => ReturnType<typeof answer>) {
  isBusy.value = true
  const how = await act()
  isBusy.value = false
  if (how !== 'done') toast.error(t(how === 'busy' ? 'bookduet.drop.errors.busy' : 'bookduet.drop.errors.save'))
}

function handleChoose(id: string | number) {
  if (Number(id)) void doing(() => choose(Number(id)))
}

function handleAnswer(id: number, same: boolean) {
  void doing(() => answer(id, same))
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-3xl flex-col gap-6 pt-2 pb-8">
    <PageTitleRow :title="t('bookduet.drop.title')" :icon="FolderInput" />

    <p v-if="!drops && failed" role="alert" class="text-destructive">{{ t('bookduet.drop.errors.load') }}</p>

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
          <Select :model-value="drops.library?.id ?? 0" :disabled="isBusy" @update:model-value="handleChoose">
            <option :value="0" disabled>{{ t('bookduet.drop.choose') }}</option>
            <option v-for="each in drops.libraries" :key="each.id" :value="each.id">{{ each.name }}</option>
          </Select>
        </label>
      </section>

      <section v-if="drops.questions.length > 0" aria-labelledby="drop-questions">
        <h2 id="drop-questions" class="text-lg font-semibold text-foreground">
          {{ t('bookduet.drop.questions', { count: drops.questions.length }) }}
        </h2>
        <p class="mb-3 text-sm text-muted-foreground">{{ t('bookduet.drop.questionsHint') }}</p>
        <ul class="flex flex-col gap-3">
          <DropQuestionCard v-for="question in drops.questions" :key="question.id" :question="question" :is-busy="isBusy" @answer="handleAnswer" />
        </ul>
      </section>

      <section aria-labelledby="drop-recent">
        <h2 id="drop-recent" class="text-lg font-semibold text-foreground">{{ t('bookduet.drop.recent') }}</h2>
        <p v-if="drops.recent.length === 0" class="text-muted-foreground">{{ t('bookduet.drop.nothing') }}</p>
        <ul v-else class="divide-y divide-border">
          <DropReportRow v-for="report in drops.recent" :key="report.id" :report="report" />
        </ul>
      </section>
    </template>
  </div>
</template>
