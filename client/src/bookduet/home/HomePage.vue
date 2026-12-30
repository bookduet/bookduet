<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useIntervalFn } from '@vueuse/core'
import { House, Settings2 } from '@lucide/vue'
import PageTitleRow from '@/components/page-header/PageTitleRow.vue'
import { Button } from '@/components/ui/button'
import { useAuth } from '@/features/auth/composables/useAuth'
import { usePermissions } from '@/features/auth/composables/usePermissions'
import DashboardWelcome from '@/features/dashboard/components/DashboardWelcome.vue'
import { getDashboardGreetingLabel } from '@/features/dashboard/lib/greeting'
import { useLibraries } from '@/features/library/composables/useLibraries'
import { useOnboardingTour } from '@/features/onboarding/composables/useOnboardingTour'
import ListState from '../ListState.vue'
import { zoneHere } from '../times'
import ArrangePanel from './ArrangePanel.vue'
import HomeBoard from './HomeBoard.vue'
import { ARRANGE } from './parts'
import { useHome } from './useHome'

/** In place of BookOrbit's dashboard, with its welcome when there is no library yet and its tour. */
const props = defineProps<{ returningFromPdf?: boolean }>()
const { t } = useI18n()
const { user } = useAuth()
const { hasPermission } = usePermissions()
const { libraries, loaded, error, fetchLibraries } = useLibraries()
const { maybeStartTour } = useOnboardingTour()
const { home } = useHome()

const isArranging = ref(false)
const now = ref(new Date())
const greeting = computed(() => t(`bookduet.home.greeting.${getDashboardGreetingLabel(now.value, user.value?.settings?.timezone ?? zoneHere())}`))
let tour: number | undefined

useIntervalFn(() => (now.value = new Date()), 60_000)
onMounted(() => {
  void fetchLibraries()
  if (!props.returningFromPdf) tour = window.setTimeout(maybeStartTour, 500)
})
onUnmounted(() => window.clearTimeout(tour))
</script>

<template>
  <div class="mx-auto flex w-full max-w-6xl flex-col gap-4 pt-2 pb-8">
    <PageTitleRow :title="greeting" :icon="House">
      <template v-if="loaded && libraries.length && home" #actions>
        <Button :id="ARRANGE" type="button" variant="secondary" :aria-label="t('bookduet.home.arrange')" @click="isArranging = true">
          <Settings2 class="size-4" aria-hidden="true" /><span class="max-sm:hidden">{{ t('bookduet.home.arrange') }}</span>
        </Button>
      </template>
    </PageTitleRow>
    <ListState v-if="!loaded" :failed="error" :is-loading="!error" @again="fetchLibraries" />
    <DashboardWelcome v-else-if="!libraries.length" :can-create="hasPermission('manage_libraries')" />
    <HomeBoard v-else />
    <ArrangePanel v-model:open="isArranging" />
  </div>
</template>
