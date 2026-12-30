import type { Component } from 'vue'
import type { HomePart } from '@bookorbit/types'
import BestsellersCard from './BestsellersCard.vue'
import ContinueCard from './ContinueCard.vue'
import OrbitCard from './OrbitCard.vue'
import OwnRow from './OwnRow.vue'
import PassageCard from './PassageCard.vue'
import PickCard from './PickCard.vue'
import SeriesCard from './SeriesCard.vue'
import SuggestedRows from './SuggestedRows.vue'
import WeekCard from './WeekCard.vue'

/** What shows each part. It is told which one it is. */
export const CARDS: Record<HomePart, Component> = {
  Continue: ContinueCard,
  Week: WeekCard,
  Pick: PickCard,
  Series: SeriesCard,
  BecauseOf: SuggestedRows,
  Bestsellers: BestsellersCard,
  Added: OwnRow,
  Loved: SuggestedRows,
  Wanted: OwnRow,
  Authors: OwnRow,
  Short: SuggestedRows,
  Audio: SuggestedRows,
  Passage: PassageCard,
  Streak: OrbitCard,
  Challenge: OrbitCard,
}
