import { computed } from 'vue'
import type { WebsiteChoice } from '@bookorbit/types'
import { countryOfBrowser } from '../countries'
import { sharedAnswer } from '../sharedAnswer'
import { send } from '../useAnswer'

const PATH = '/api/v1/bookduet/website/choice'
const useShared = sharedAnswer<WebsiteChoice>(PATH)
let asking: Promise<boolean> | null = null

/** How the reader wants our pages. Asked once, however many covers want to know. */
export function useWebsiteChoice() {
  const { answer, load, reload } = useShared()

  /** False when there is no answer. */
  async function ask(): Promise<boolean> {
    if (answer.value) return true
    asking ??= load()
      .then(settle)
      .finally(() => (asking = null))
    return asking
  }

  /** Ratings are of the reader's country, which without the app only their browser knows. */
  function settle(isThere: boolean): boolean {
    const country = answer.value?.country === null ? countryOfBrowser() : undefined
    if (country) void send(PATH, 'PUT', { country })
    return isThere
  }

  async function choose(choice: Pick<WebsiteChoice, 'showsRatings'>): Promise<boolean> {
    const isDone = await send(PATH, 'PUT', choice)
    await reload()
    return isDone
  }
  /** False until the server said so: nothing jumps in to be taken away again. */
  const showsRatings = computed(() => answer.value?.showsRatings === true)
  const hidesRatings = computed(() => answer.value?.showsRatings === false)
  const takesRequests = computed(() => answer.value?.takesRequests === true)
  return { choice: answer, showsRatings, hidesRatings, takesRequests, ask, reload, choose }
}
