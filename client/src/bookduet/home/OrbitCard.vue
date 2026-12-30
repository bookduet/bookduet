<script setup lang="ts">
import type { HomePart } from '@bookorbit/types'
import MonthlyChallengeWidget from '@/features/dashboard/components/widgets/MonthlyChallengeWidget.vue'
import ReadingStreakWidget from '@/features/dashboard/components/widgets/ReadingStreakWidget.vue'
import { HALF } from './parts'
import { useShown } from './useHome'

/** A card of BookOrbit's dashboard, as it is there. */
const props = defineProps<{ part: HomePart }>()
useShown(() => props.part)
</script>

<template>
  <component :is="part === 'Streak' ? ReadingStreakWidget : MonthlyChallengeWidget" :class="HALF" />
</template>
