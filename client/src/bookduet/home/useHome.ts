import { computed, onMounted, onUnmounted, reactive } from 'vue'
import { toast } from 'vue-sonner'
import type { HomeArrangement, HomeList, HomePart, MyHome } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { i18n } from '@/i18n'
import { sharedAnswer } from '../sharedAnswer'
import { send } from '../useAnswer'

const PATH = '/api/v1/bookduet/home'
const useShared = sharedAnswer<MyHome>(PATH)
let asking: { by?: number; answer: Promise<boolean> } | null = null
/** One after the other, so that the last change is the one that stays. */
let saving: Promise<unknown> = Promise.resolve()
let changes = 0
let waiting = 0
/** The parts with something to show, by how many cards each has. */
const shown = reactive(new Map<HomePart, number>())

/** Says that a card of this part is there, for as long as it is. */
export function useShown(part: () => HomePart) {
  const count = (by: 1 | -1) => shown.set(part(), (shown.get(part()) ?? 0) + by)
  onMounted(() => count(1))
  onUnmounted(() => count(-1))
}

/** What is on Home, in its order. A change shows at once. */
export function useHome() {
  const { user } = useAuth()
  const { answer: home, load, reload, keep } = useShared()
  const parts = computed(() => home.value?.parts ?? [])
  const onPhone = computed(() => home.value?.onPhone ?? [])
  const has = (part: HomePart) => parts.value.includes(part)

  /** Asked once, however many menus want to know. False when there is no answer. */
  async function ask(): Promise<boolean> {
    if (home.value) return true
    const by = user.value?.id
    if (asking?.by !== by) asking = null
    asking ??= { by, answer: load().finally(() => (asking = null)) }
    return asking.answer
  }

  /** It may have been arranged in another window since. What is on its way there comes first. */
  async function refresh(): Promise<void> {
    if (home.value && waiting === 0) await reload()
  }

  async function change(changed: Partial<HomeArrangement>): Promise<void> {
    if (!home.value) return
    const { onPhone: ofPhone, ...mineNow } = { ...home.value, ...changed }
    keep({ ...mineNow, ...(ofPhone && { onPhone: ofPhone }) })
    const [mine, by] = [++changes, user.value?.id]
    waiting++
    // Whoever signed in meanwhile has a Home of their own.
    const saved = saving.then(() => by !== user.value?.id || send(PATH, 'PUT', mineNow))
    saving = saved.finally(() => waiting--)
    // A later change has this one in it.
    if ((await saved) || mine !== changes) return
    toast.error(i18n.global.t('bookduet.discover.notSaved'))
    await reload()
  }

  const arrange = (now: HomePart[]) => change({ parts: now })
  const add = (part: HomePart) => (has(part) ? Promise.resolve() : arrange([...parts.value, part]))
  const takeAway = (part: HomePart) => arrange(parts.value.filter((each) => each !== part))
  const choose = (list: HomeList) => change({ list })

  function moveTo(part: HomePart, to: number): Promise<void> {
    if (!has(part) || to < 0 || to >= parts.value.length) return Promise.resolve()
    const now = parts.value.filter((each) => each !== part)
    now.splice(to, 0, part)
    return arrange(now)
  }
  const move = (part: HomePart, by: 1 | -1) => moveTo(part, parts.value.indexOf(part) + by)

  /** Where the next part is that can be seen. -1 when there is none. */
  function placeBeside(part: HomePart, by: 1 | -1): number {
    const at = parts.value.indexOf(part)
    const others = by > 0 ? parts.value.slice(at + 1) : parts.value.slice(0, at).reverse()
    const next = others.find((each) => shown.get(each))
    return next ? parts.value.indexOf(next) : -1
  }

  return { home, parts, onPhone, has, ask, refresh, arrange, add, takeAway, move, moveTo, placeBeside, choose }
}
